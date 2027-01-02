#include "NokiaFileManagerService.hpp"

#include <algorithm>
#include <cctype>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <system_error>

namespace fs = std::filesystem;

namespace nokia {

namespace {

std::string toLowerAscii(std::string s) {
    for (char& ch : s) {
        ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    }
    return s;
}

bool containsIgnoreCaseAscii(const std::string& haystack, const std::string& needle) {
    if (needle.empty()) return true;
    return toLowerAscii(haystack).find(toLowerAscii(needle)) != std::string::npos;
}

int64_t toEpochMs(fs::file_time_type ftime) {
    std::error_code ec;
    (void)ec;
    const auto nowSys = std::chrono::system_clock::now();
    const auto nowFs = fs::file_time_type::clock::now();
    const auto approxSys = nowSys + std::chrono::duration_cast<std::chrono::system_clock::duration>(ftime - nowFs);
    return std::chrono::duration_cast<std::chrono::milliseconds>(approxSys.time_since_epoch()).count();
}

bool isInvalidFilenameChar(char c) {
    const unsigned char uc = static_cast<unsigned char>(c);
    if (uc < 32) return true;
    switch (c) {
        case '\\':
        case '/':
        case ':':
        case '*':
        case '?':
        case '"':
        case '<':
        case '>':
        case '|':
            return true;
        default:
            return false;
    }
}

bool isSubPathOrEqual(const std::string& candidate, const std::string& base) {
    if (base.empty()) return true;
    if (candidate == base) return true;
    if (candidate.size() > base.size() &&
        candidate.compare(0, base.size(), base) == 0 &&
        candidate[base.size()] == '/') {
        return true;
    }
    return false;
}

} // namespace

const std::vector<std::string>& NokiaFileManagerService::builtInFolders() {
    static const std::vector<std::string> kFolders = {
        "Images", "Videos", "Music", "Recordings", "Apps", "Others"
    };
    return kFolders;
}

JarValidationStatus NokiaFileManagerService::validateJarSize(uint64_t sizeBytes) noexcept {
    if (sizeBytes == 0ULL) return JarValidationStatus::MISSING_OR_EMPTY;
    if (sizeBytes > kMaxJarFileBytes) return JarValidationStatus::TOO_LARGE;
    return JarValidationStatus::OK;
}

JarValidationStatus NokiaFileManagerService::validateJarFile(const std::string& absPath, uint64_t* outSizeBytes) {
    if (outSizeBytes) *outSizeBytes = 0ULL;
    if (absPath.empty()) return JarValidationStatus::MISSING_OR_EMPTY;
    const fs::path p(absPath);
    std::error_code ec;
    if (!fs::exists(p, ec) || ec || !fs::is_regular_file(p, ec) || ec) {
        return JarValidationStatus::MISSING_OR_EMPTY;
    }
    const std::string ext = toLowerAscii(p.extension().string());
    if (ext != ".jar") {
        return JarValidationStatus::NOT_A_JAR;
    }
    const uintmax_t sz = fs::file_size(p, ec);
    if (ec) {
        return JarValidationStatus::MISSING_OR_EMPTY;
    }
    if (outSizeBytes) *outSizeBytes = static_cast<uint64_t>(sz);
    return validateJarSize(static_cast<uint64_t>(sz));
}

const NokiaFileManagerService::VolumeMount& NokiaFileManagerService::mountFor(NokiaStorageVolume volume) const noexcept {
    return (volume == NokiaStorageVolume::MEMORY_CARD) ? sdMount_ : phoneMount_;
}

void NokiaFileManagerService::ensureBuiltInDirs(const std::string& rootPath) {
    if (rootPath.empty()) return;
    std::error_code ec;
    fs::create_directories(fs::path(rootPath), ec);
    for (const auto& name : builtInFolders()) {
        fs::create_directories(fs::path(rootPath) / name, ec);
    }
}

void NokiaFileManagerService::setStorageRoot(NokiaStorageVolume volume, const std::string& rootPath, bool mounted) {
    VolumeMount& target = (volume == NokiaStorageVolume::MEMORY_CARD) ? sdMount_ : phoneMount_;
    target.rootPath = rootPath;
    target.mounted = mounted && !rootPath.empty();
    if (target.mounted) {
        ensureBuiltInDirs(target.rootPath);
    }
}

bool NokiaFileManagerService::isStorageMounted(NokiaStorageVolume volume) const {
    const auto& m = mountFor(volume);
    if (!m.mounted || m.rootPath.empty()) return false;
    std::error_code ec;
    return fs::exists(fs::path(m.rootPath), ec);
}

std::string NokiaFileManagerService::storageRoot(NokiaStorageVolume volume) const {
    const auto& m = mountFor(volume);
    return m.mounted ? m.rootPath : std::string{};
}

std::string NokiaFileManagerService::sanitizeName(const std::string& rawName) {
    std::string out;
    out.reserve(rawName.size());
    for (char c : rawName) {
        if (!isInvalidFilenameChar(c)) {
            out.push_back(c);
        }
    }
    // Strip ".." sequences
    size_t pos = 0;
    while ((pos = out.find("..", pos)) != std::string::npos) {
        out.erase(pos, 2);
    }
    // Trim leading/trailing whitespace and dots
    while (!out.empty() && (std::isspace(static_cast<unsigned char>(out.front())) || out.front() == '.')) {
        out.erase(out.begin());
    }
    while (!out.empty() && (std::isspace(static_cast<unsigned char>(out.back())) || out.back() == '.')) {
        out.pop_back();
    }
    return out;
}

std::string NokiaFileManagerService::normalizeRelPath(const std::string& rawRelPath) {
    std::string clean;
    std::string segment;
    auto flushSegment = [&]() {
        if (segment.empty() || segment == ".") {
            segment.clear();
            return;
        }
        if (segment == "..") {
            segment.clear();
            return;
        }
        std::string safeSeg;
        for (char c : segment) {
            if (!isInvalidFilenameChar(c)) {
                safeSeg.push_back(c);
            }
        }
        while (!safeSeg.empty() && std::isspace(static_cast<unsigned char>(safeSeg.front()))) {
            safeSeg.erase(safeSeg.begin());
        }
        while (!safeSeg.empty() && std::isspace(static_cast<unsigned char>(safeSeg.back()))) {
            safeSeg.pop_back();
        }
        if (!safeSeg.empty() && safeSeg != "." && safeSeg != "..") {
            if (!clean.empty()) clean.push_back('/');
            clean += safeSeg;
        }
        segment.clear();
    };

    for (char c : rawRelPath) {
        if (c == '/' || c == '\\') {
            flushSegment();
        } else {
            segment.push_back(c);
        }
    }
    flushSegment();
    return clean;
}

bool NokiaFileManagerService::isBuiltInFolder(const std::string& relPath) {
    const std::string norm = normalizeRelPath(relPath);
    if (norm.empty() || norm.find('/') != std::string::npos) return false;
    const auto& builtins = builtInFolders();
    return std::find(builtins.begin(), builtins.end(), norm) != builtins.end();
}

std::string NokiaFileManagerService::joinRel(const std::string& parent, const std::string& child) {
    const std::string p = normalizeRelPath(parent);
    const std::string c = normalizeRelPath(child);
    if (p.empty()) return c;
    if (c.empty()) return p;
    return p + "/" + c;
}

std::string NokiaFileManagerService::resolveAbsolutePath(NokiaStorageVolume volume, const std::string& normRelPath) const {
    const auto& m = mountFor(volume);
    if (!m.mounted || m.rootPath.empty()) return {};
    fs::path p(m.rootPath);
    if (!normRelPath.empty()) {
        p /= fs::path(normRelPath);
    }
    return p.lexically_normal().string();
}

std::string NokiaFileManagerService::uniqueDestName(const std::string& dirAbsPath, const std::string& baseName) {
    std::string safe = sanitizeName(baseName);
    if (safe.empty()) safe = "item";
    std::error_code ec;
    fs::path candidate = fs::path(dirAbsPath) / safe;
    if (!fs::exists(candidate, ec)) return safe;

    const size_t dotPos = safe.rfind('.');
    const bool hasExt = (dotPos != std::string::npos && dotPos > 0);
    const std::string stem = hasExt ? safe.substr(0, dotPos) : safe;
    const std::string ext = hasExt ? safe.substr(dotPos) : "";

    for (int i = 1; i < 10000; ++i) {
        const std::string next = stem + "_" + std::to_string(i) + ext;
        if (!fs::exists(fs::path(dirAbsPath) / next, ec)) {
            return next;
        }
    }
    return safe;
}

std::vector<NokiaFsEntry> NokiaFileManagerService::listEntries(
    NokiaStorageVolume volume,
    const std::string& relPath,
    FileSortOrder sortOrder,
    const std::string& searchQuery
) const {
    std::vector<NokiaFsEntry> dirs;
    std::vector<NokiaFsEntry> files;
    const auto& m = mountFor(volume);
    if (!m.mounted || m.rootPath.empty()) return {};

    const std::string normDir = normalizeRelPath(relPath);
    const std::string absDir = resolveAbsolutePath(volume, normDir);
    if (absDir.empty()) return {};

    std::error_code ec;
    if (!fs::exists(absDir, ec) || !fs::is_directory(absDir, ec)) return {};

    for (fs::directory_iterator it(absDir, fs::directory_options::skip_permission_denied, ec), end;
         !ec && it != end;
         it.increment(ec)) {
        const fs::directory_entry& de = *it;
        const std::string name = de.path().filename().string();
        if (name.empty() || name.front() == '.') continue;
        if (!searchQuery.empty() && !containsIgnoreCaseAscii(name, searchQuery)) continue;

        NokiaFsEntry entry;
        entry.name = name;
        entry.relPath = joinRel(normDir, name);
        entry.isDirectory = de.is_directory(ec);
        ec.clear();
        entry.isBuiltIn = entry.isDirectory && isBuiltInFolder(entry.relPath);
        const auto ftime = de.last_write_time(ec);
        entry.modifiedMs = ec ? 0 : toEpochMs(ftime);
        ec.clear();

        if (entry.isDirectory) {
            uint32_t children = 0;
            for (fs::directory_iterator cit(de.path(), fs::directory_options::skip_permission_denied, ec), cend;
                 !ec && cit != cend;
                 cit.increment(ec)) {
                const std::string cname = cit->path().filename().string();
                if (!cname.empty() && cname.front() != '.') {
                    children++;
                }
            }
            ec.clear();
            entry.childCount = children;
            dirs.push_back(std::move(entry));
        } else {
            const uintmax_t sz = de.file_size(ec);
            entry.sizeBytes = ec ? 0ULL : static_cast<uint64_t>(sz);
            ec.clear();
            files.push_back(std::move(entry));
        }
    }

    auto sortCmp = [sortOrder](const NokiaFsEntry& a, const NokiaFsEntry& b) {
        switch (sortOrder) {
            case FileSortOrder::NAME:
                return toLowerAscii(a.name) < toLowerAscii(b.name);
            case FileSortOrder::SIZE:
                if (a.isDirectory != b.isDirectory) return a.isDirectory;
                if (a.isDirectory) {
                    if (a.childCount != b.childCount) return a.childCount > b.childCount;
                } else {
                    if (a.sizeBytes != b.sizeBytes) return a.sizeBytes > b.sizeBytes;
                }
                return toLowerAscii(a.name) < toLowerAscii(b.name);
            case FileSortOrder::DATE:
            default:
                if (a.modifiedMs != b.modifiedMs) return a.modifiedMs > b.modifiedMs;
                return toLowerAscii(a.name) < toLowerAscii(b.name);
        }
    };

    if (sortOrder == FileSortOrder::NAME) {
        std::sort(dirs.begin(), dirs.end(), sortCmp);
    } else {
        std::sort(dirs.begin(), dirs.end(), [&sortCmp](const NokiaFsEntry& a, const NokiaFsEntry& b) {
            if (a.isBuiltIn != b.isBuiltIn) return a.isBuiltIn;
            return sortCmp(a, b);
        });
    }
    std::sort(files.begin(), files.end(), sortCmp);

    dirs.reserve(dirs.size() + files.size());
    for (auto& f : files) {
        dirs.push_back(std::move(f));
    }
    return dirs;
}

NokiaVolumeStats NokiaFileManagerService::volumeStats(NokiaStorageVolume volume) const {
    NokiaVolumeStats stats{};
    const auto& m = mountFor(volume);
    if (!m.mounted || m.rootPath.empty()) return stats;
    std::error_code ec;
    if (!fs::exists(m.rootPath, ec)) return stats;
    stats.mounted = true;

    const fs::space_info sp = fs::space(m.rootPath, ec);
    if (!ec) {
        stats.totalBytes = static_cast<uint64_t>(sp.capacity);
        stats.freeBytes = static_cast<uint64_t>(sp.available);
    }
    ec.clear();

    uint64_t used = 0;
    for (fs::recursive_directory_iterator it(m.rootPath, fs::directory_options::skip_permission_denied, ec), end;
         !ec && it != end;
         it.increment(ec)) {
        const bool isReg = it->is_regular_file(ec);
        if (!ec && isReg) {
            const uintmax_t sz = it->file_size(ec);
            if (!ec) used += static_cast<uint64_t>(sz);
        }
        ec.clear();
    }
    stats.usedByFilesBytes = used;
    return stats;
}

bool NokiaFileManagerService::createFolder(
    NokiaStorageVolume volume,
    const std::string& parentRelPath,
    const std::string& folderName,
    std::string& outRelPath
) const {
    outRelPath.clear();
    const std::string cleanName = sanitizeName(folderName);
    if (cleanName.empty()) return false;
    const std::string normParent = normalizeRelPath(parentRelPath);
    const std::string parentAbs = resolveAbsolutePath(volume, normParent);
    if (parentAbs.empty()) return false;

    std::error_code ec;
    fs::create_directories(fs::path(parentAbs), ec);
    const fs::path target = fs::path(parentAbs) / cleanName;
    if (fs::exists(target, ec)) {
        if (fs::is_directory(target, ec)) {
            outRelPath = joinRel(normParent, cleanName);
            return true;
        }
        return false;
    }
    if (!fs::create_directories(target, ec) || ec) return false;
    outRelPath = joinRel(normParent, cleanName);
    return true;
}

bool NokiaFileManagerService::renameEntry(
    NokiaStorageVolume volume,
    const std::string& relPath,
    const std::string& newName,
    std::string& outNewRelPath
) const {
    outNewRelPath.clear();
    const std::string normSrc = normalizeRelPath(relPath);
    if (normSrc.empty() || isBuiltInFolder(normSrc)) return false;

    const std::string cleanNew = sanitizeName(newName);
    if (cleanNew.empty()) return false;

    const size_t slashPos = normSrc.rfind('/');
    const std::string parentRel = (slashPos == std::string::npos) ? "" : normSrc.substr(0, slashPos);
    const std::string candidateRel = joinRel(parentRel, cleanNew);
    if (parentRel.empty() && isBuiltInFolder(candidateRel)) {
        // Cannot rename onto a built-in root folder name
        return false;
    }

    const std::string absSrc = resolveAbsolutePath(volume, normSrc);
    const std::string absDst = resolveAbsolutePath(volume, candidateRel);
    if (absSrc.empty() || absDst.empty()) return false;

    std::error_code ec;
    if (!fs::exists(absSrc, ec)) return false;
    if (absSrc == absDst) {
        outNewRelPath = normSrc;
        return true;
    }
    if (fs::exists(absDst, ec)) return false;

    fs::rename(fs::path(absSrc), fs::path(absDst), ec);
    if (ec) return false;
    outNewRelPath = candidateRel;
    return true;
}

bool NokiaFileManagerService::copyEntry(
    NokiaStorageVolume srcVolume,
    const std::string& srcRelPath,
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    const std::string& preferredName,
    std::string& outDestRelPath
) const {
    outDestRelPath.clear();
    const std::string normSrc = normalizeRelPath(srcRelPath);
    if (normSrc.empty()) return false;

    const std::string normDstParent = normalizeRelPath(dstParentRelPath);
    const std::string absSrc = resolveAbsolutePath(srcVolume, normSrc);
    const std::string absDstParent = resolveAbsolutePath(dstVolume, normDstParent);
    if (absSrc.empty() || absDstParent.empty()) return false;

    std::error_code ec;
    if (!fs::exists(absSrc, ec)) return false;
    const bool isDir = fs::is_directory(absSrc, ec);
    if (isDir && srcVolume == dstVolume && isSubPathOrEqual(normDstParent, normSrc)) {
        // Cannot copy a directory into itself or one of its own descendants
        return false;
    }

    fs::create_directories(fs::path(absDstParent), ec);
    const std::string baseName = preferredName.empty()
        ? fs::path(absSrc).filename().string()
        : sanitizeName(preferredName);
    const std::string finalName = uniqueDestName(absDstParent, baseName);
    const fs::path absDst = fs::path(absDstParent) / finalName;

    if (isDir) {
        fs::copy(fs::path(absSrc), absDst, fs::copy_options::recursive, ec);
    } else {
        fs::copy_file(fs::path(absSrc), absDst, fs::copy_options::none, ec);
    }
    if (ec) return false;

    outDestRelPath = joinRel(normDstParent, finalName);
    return true;
}

bool NokiaFileManagerService::moveEntry(
    NokiaStorageVolume srcVolume,
    const std::string& srcRelPath,
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    std::string& outDestRelPath
) const {
    outDestRelPath.clear();
    const std::string normSrc = normalizeRelPath(srcRelPath);
    if (normSrc.empty() || isBuiltInFolder(normSrc)) return false;

    const std::string normDstParent = normalizeRelPath(dstParentRelPath);
    if (srcVolume == dstVolume && isSubPathOrEqual(normDstParent, normSrc)) {
        return false;
    }

    const size_t slashPos = normSrc.rfind('/');
    const std::string currentParent = (slashPos == std::string::npos) ? "" : normSrc.substr(0, slashPos);
    if (srcVolume == dstVolume && currentParent == normDstParent) {
        outDestRelPath = normSrc;
        return true;
    }

    const std::string absSrc = resolveAbsolutePath(srcVolume, normSrc);
    const std::string absDstParent = resolveAbsolutePath(dstVolume, normDstParent);
    if (absSrc.empty() || absDstParent.empty()) return false;

    std::error_code ec;
    if (!fs::exists(absSrc, ec)) return false;
    fs::create_directories(fs::path(absDstParent), ec);

    const std::string srcName = fs::path(absSrc).filename().string();
    const std::string finalName = uniqueDestName(absDstParent, srcName);
    const fs::path absDst = fs::path(absDstParent) / finalName;

    fs::rename(fs::path(absSrc), absDst, ec);
    if (!ec) {
        outDestRelPath = joinRel(normDstParent, finalName);
        return true;
    }

    // Cross-volume or EXDEV fallback: copy then remove source
    ec.clear();
    const bool isDir = fs::is_directory(absSrc, ec);
    if (isDir) {
        fs::copy(fs::path(absSrc), absDst, fs::copy_options::recursive, ec);
    } else {
        fs::copy_file(fs::path(absSrc), absDst, fs::copy_options::none, ec);
    }
    if (ec) {
        std::error_code cleanupEc;
        fs::remove_all(absDst, cleanupEc);
        return false;
    }

    fs::remove_all(fs::path(absSrc), ec);
    if (ec) {
        std::error_code cleanupEc;
        fs::remove_all(absDst, cleanupEc);
        return false;
    }
    outDestRelPath = joinRel(normDstParent, finalName);
    return true;
}

bool NokiaFileManagerService::deleteEntry(
    NokiaStorageVolume volume,
    const std::string& relPath
) const {
    const std::string norm = normalizeRelPath(relPath);
    if (norm.empty() || isBuiltInFolder(norm)) return false;
    const std::string absPath = resolveAbsolutePath(volume, norm);
    if (absPath.empty()) return false;

    std::error_code ec;
    if (!fs::exists(absPath, ec)) return true;
    fs::remove_all(fs::path(absPath), ec);
    return !ec;
}

bool NokiaFileManagerService::writeTextFile(
    NokiaStorageVolume volume,
    const std::string& parentRelPath,
    const std::string& fileName,
    const std::string& content,
    std::string& outRelPath
) const {
    outRelPath.clear();
    const std::string normParent = normalizeRelPath(parentRelPath);
    const std::string absParent = resolveAbsolutePath(volume, normParent);
    if (absParent.empty()) return false;

    std::error_code ec;
    fs::create_directories(fs::path(absParent), ec);
    const std::string finalName = uniqueDestName(absParent, fileName);
    const fs::path target = fs::path(absParent) / finalName;

    std::ofstream ofs(target, std::ios::binary | std::ios::trunc);
    if (!ofs.is_open()) return false;
    ofs.write(content.data(), static_cast<std::streamsize>(content.size()));
    ofs.close();
    if (!ofs) return false;

    outRelPath = joinRel(normParent, finalName);
    return true;
}

void NokiaFileManagerService::setClipboard(
    FileClipboardOp op,
    NokiaStorageVolume sourceVolume,
    const std::string& sourceRelPath,
    const std::string& displayName,
    bool isDirectory
) {
    if (op == FileClipboardOp::NONE) {
        clearClipboard();
        return;
    }
    const std::string norm = normalizeRelPath(sourceRelPath);
    if (norm.empty()) {
        clearClipboard();
        return;
    }
    if (op == FileClipboardOp::MOVE && isBuiltInFolder(norm)) {
        clearClipboard();
        return;
    }
    clipboard_.op = op;
    clipboard_.sourceVolume = sourceVolume;
    clipboard_.sourceRelPath = norm;
    clipboard_.displayName = displayName.empty()
        ? fs::path(norm).filename().string()
        : displayName;
    clipboard_.isDirectory = isDirectory;
}

void NokiaFileManagerService::clearClipboard() {
    clipboard_ = NokiaFileClipboard{};
}

NokiaFileClipboard NokiaFileManagerService::clipboard() const {
    return clipboard_;
}

bool NokiaFileManagerService::pasteClipboard(
    NokiaStorageVolume dstVolume,
    const std::string& dstParentRelPath,
    std::string& outDestRelPath
) {
    outDestRelPath.clear();
    if (!clipboard_.hasItem()) return false;

    bool ok = false;
    if (clipboard_.op == FileClipboardOp::MOVE) {
        ok = moveEntry(
            clipboard_.sourceVolume,
            clipboard_.sourceRelPath,
            dstVolume,
            dstParentRelPath,
            outDestRelPath
        );
        if (ok) {
            clearClipboard();
        }
    } else if (clipboard_.op == FileClipboardOp::COPY) {
        ok = copyEntry(
            clipboard_.sourceVolume,
            clipboard_.sourceRelPath,
            dstVolume,
            dstParentRelPath,
            "",
            outDestRelPath
        );
    }
    return ok;
}

FileSortOrder NokiaFileManagerService::cycleSortOrder() noexcept {
    switch (sortOrder_) {
        case FileSortOrder::DATE: sortOrder_ = FileSortOrder::NAME; break;
        case FileSortOrder::NAME: sortOrder_ = FileSortOrder::SIZE; break;
        case FileSortOrder::SIZE:
        default: sortOrder_ = FileSortOrder::DATE; break;
    }
    return sortOrder_;
}

} // namespace nokia
