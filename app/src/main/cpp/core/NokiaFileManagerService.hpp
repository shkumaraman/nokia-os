#ifndef NOKIA_FILE_MANAGER_SERVICE_HPP
#define NOKIA_FILE_MANAGER_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class NokiaStorageVolume : int32_t {
    PHONE = 0,
    MEMORY_CARD = 1
};

enum class FileSortOrder : int32_t {
    DATE = 0,
    NAME = 1,
    SIZE = 2
};

enum class FileClipboardOp : int32_t {
    NONE = 0,
    COPY = 1,
    MOVE = 2
};

struct NokiaFsEntry {
    std::string name;
    std::string relPath;
    bool isDirectory = false;
    uint64_t sizeBytes = 0;
    int64_t modifiedMs = 0;
    bool isBuiltIn = false;
    uint32_t childCount = 0;
};

struct NokiaFileClipboard {
    FileClipboardOp op = FileClipboardOp::NONE;
    NokiaStorageVolume sourceVolume = NokiaStorageVolume::PHONE;
    std::string sourceRelPath;
    std::string displayName;
    bool isDirectory = false;

    [[nodiscard]] bool hasItem() const noexcept {
        return op != FileClipboardOp::NONE && !sourceRelPath.empty();
    }
};

struct NokiaVolumeStats {
    uint64_t totalBytes = 0;
    uint64_t freeBytes = 0;
    uint64_t usedByFilesBytes = 0;
    bool mounted = false;
};

enum class JarValidationStatus : int32_t {
    OK = 0,
    MISSING_OR_EMPTY = 1,
    TOO_LARGE = 2,
    NOT_A_JAR = 3
};

/**
 * Pure C++20 Nokia S40 OS File Manager Core Service.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 * Owns storage volume mount paths, path-traversal sanitization, built-in folder protection,
 * recursive directory indexing/sorting/filtering, copy/move/rename/delete/mkdir, OS clipboard,
 * and canonical J2ME JAR file size validation (32 MB OS cap).
 */
class NokiaFileManagerService {
public:
    static constexpr uint64_t kMaxJarFileBytes = 32ULL * 1024ULL * 1024ULL;

    static const std::vector<std::string>& builtInFolders();

    [[nodiscard]] static JarValidationStatus validateJarSize(uint64_t sizeBytes) noexcept;
    [[nodiscard]] static JarValidationStatus validateJarFile(const std::string& absPath, uint64_t* outSizeBytes = nullptr);

    void setStorageRoot(NokiaStorageVolume volume, const std::string& rootPath, bool mounted);
    [[nodiscard]] bool isStorageMounted(NokiaStorageVolume volume) const;
    [[nodiscard]] std::string storageRoot(NokiaStorageVolume volume) const;

    [[nodiscard]] static std::string sanitizeName(const std::string& rawName);
    [[nodiscard]] static std::string normalizeRelPath(const std::string& rawRelPath);
    [[nodiscard]] static bool isBuiltInFolder(const std::string& relPath);

    [[nodiscard]] std::vector<NokiaFsEntry> listEntries(
        NokiaStorageVolume volume,
        const std::string& relPath,
        FileSortOrder sortOrder = FileSortOrder::DATE,
        const std::string& searchQuery = ""
    ) const;

    [[nodiscard]] NokiaVolumeStats volumeStats(NokiaStorageVolume volume) const;

    bool createFolder(
        NokiaStorageVolume volume,
        const std::string& parentRelPath,
        const std::string& folderName,
        std::string& outRelPath
    ) const;

    bool renameEntry(
        NokiaStorageVolume volume,
        const std::string& relPath,
        const std::string& newName,
        std::string& outNewRelPath
    ) const;

    bool copyEntry(
        NokiaStorageVolume srcVolume,
        const std::string& srcRelPath,
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        const std::string& preferredName,
        std::string& outDestRelPath
    ) const;

    bool moveEntry(
        NokiaStorageVolume srcVolume,
        const std::string& srcRelPath,
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        std::string& outDestRelPath
    ) const;

    bool deleteEntry(
        NokiaStorageVolume volume,
        const std::string& relPath
    ) const;

    bool writeTextFile(
        NokiaStorageVolume volume,
        const std::string& parentRelPath,
        const std::string& fileName,
        const std::string& content,
        std::string& outRelPath
    ) const;

    void setClipboard(
        FileClipboardOp op,
        NokiaStorageVolume sourceVolume,
        const std::string& sourceRelPath,
        const std::string& displayName,
        bool isDirectory
    );
    void clearClipboard();
    [[nodiscard]] NokiaFileClipboard clipboard() const;

    bool pasteClipboard(
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        std::string& outDestRelPath
    );

    [[nodiscard]] FileSortOrder sortOrder() const noexcept { return sortOrder_; }
    void setSortOrder(FileSortOrder order) noexcept { sortOrder_ = order; }
    FileSortOrder cycleSortOrder() noexcept;

private:
    struct VolumeMount {
        std::string rootPath;
        bool mounted = false;
    };

    VolumeMount phoneMount_{};
    VolumeMount sdMount_{};
    NokiaFileClipboard clipboard_{};
    FileSortOrder sortOrder_ = FileSortOrder::DATE;

    [[nodiscard]] const VolumeMount& mountFor(NokiaStorageVolume volume) const noexcept;
    [[nodiscard]] std::string resolveAbsolutePath(NokiaStorageVolume volume, const std::string& normRelPath) const;
    static void ensureBuiltInDirs(const std::string& rootPath);
    static std::string joinRel(const std::string& parent, const std::string& child);
    static std::string uniqueDestName(const std::string& dirAbsPath, const std::string& baseName);
};

} // namespace nokia

#endif // NOKIA_FILE_MANAGER_SERVICE_HPP
