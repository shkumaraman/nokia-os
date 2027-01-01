#include "NokiaDatabase.hpp"

#include "../third_party/sqlite3.h"

#include <algorithm>
#include <cstring>

namespace nokia {
namespace {

std::string colText(sqlite3_stmt* stmt, int col) {
    const unsigned char* txt = sqlite3_column_text(stmt, col);
    const int bytes = sqlite3_column_bytes(stmt, col);
    if (txt == nullptr || bytes <= 0) return {};
    return std::string(reinterpret_cast<const char*>(txt), static_cast<size_t>(bytes));
}

void bindText(sqlite3_stmt* stmt, int idx, const std::string& value) {
    sqlite3_bind_text(stmt, idx, value.c_str(), static_cast<int>(value.size()), SQLITE_TRANSIENT);
}

struct StmtGuard {
    sqlite3_stmt* stmt = nullptr;
    ~StmtGuard() {
        if (stmt != nullptr) {
            sqlite3_finalize(stmt);
        }
    }
};

} // namespace

NokiaDatabase::~NokiaDatabase() {
    close();
}

void NokiaDatabase::setLastErrorUnlocked() {
    if (db_ != nullptr) {
        const char* msg = sqlite3_errmsg(db_);
        lastError_ = msg != nullptr ? msg : "unknown sqlite error";
    }
}

bool NokiaDatabase::execUnlocked(const char* sql) {
    if (db_ == nullptr || sql == nullptr) return false;
    char* err = nullptr;
    const int rc = sqlite3_exec(db_, sql, nullptr, nullptr, &err);
    if (rc != SQLITE_OK) {
        lastError_ = err != nullptr ? err : sqlite3_errstr(rc);
        sqlite3_free(err);
        return false;
    }
    return true;
}

bool NokiaDatabase::createSchemaUnlocked() {
    static constexpr const char* kSchemaSql =
        "CREATE TABLE IF NOT EXISTS contacts ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "name TEXT NOT NULL,"
        "phone TEXT NOT NULL,"
        "phone2 TEXT NOT NULL DEFAULT '',"
        "email TEXT NOT NULL DEFAULT '',"
        "groupName TEXT NOT NULL DEFAULT 'None',"
        "speedDialKey INTEGER,"
        "storage TEXT NOT NULL DEFAULT 'Phone',"
        "extraPhonesJson TEXT NOT NULL DEFAULT ''"
        ");"
        "CREATE TABLE IF NOT EXISTS messages ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "folder TEXT NOT NULL,"
        "senderOrRecipient TEXT NOT NULL,"
        "subject TEXT NOT NULL DEFAULT '',"
        "body TEXT NOT NULL,"
        "timestamp INTEGER NOT NULL,"
        "isRead INTEGER NOT NULL DEFAULT 0,"
        "type TEXT NOT NULL DEFAULT 'SMS',"
        "attachmentPath TEXT NOT NULL DEFAULT '',"
        "attachmentName TEXT NOT NULL DEFAULT '',"
        "attachmentMime TEXT NOT NULL DEFAULT '',"
        "attachmentSizeKb INTEGER NOT NULL DEFAULT 0,"
        "deliveryStatus TEXT NOT NULL DEFAULT 'Delivered',"
        "simSlot TEXT NOT NULL DEFAULT '',"
        "attachmentsJson TEXT NOT NULL DEFAULT '',"
        "recipientStatusesJson TEXT NOT NULL DEFAULT ''"
        ");"
        "CREATE TABLE IF NOT EXISTS call_logs ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "name TEXT NOT NULL,"
        "number TEXT NOT NULL,"
        "type TEXT NOT NULL,"
        "timestamp INTEGER NOT NULL,"
        "durationSeconds INTEGER NOT NULL DEFAULT 0"
        ");"
        "CREATE TABLE IF NOT EXISTS files ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "name TEXT NOT NULL,"
        "folder TEXT NOT NULL,"
        "storage TEXT NOT NULL DEFAULT 'Phone',"
        "mimeType TEXT NOT NULL DEFAULT 'image/jpeg',"
        "sizeKb INTEGER NOT NULL DEFAULT 0,"
        "resourceKey TEXT NOT NULL DEFAULT '',"
        "contentText TEXT NOT NULL DEFAULT '',"
        "createdAt INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS calendar_events ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "title TEXT NOT NULL,"
        "note TEXT NOT NULL DEFAULT '',"
        "dateIso TEXT NOT NULL,"
        "timeHm TEXT NOT NULL DEFAULT '09:00',"
        "type TEXT NOT NULL DEFAULT 'Reminder',"
        "isDone INTEGER NOT NULL DEFAULT 0"
        ");"
        "CREATE TABLE IF NOT EXISTS notes ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "title TEXT NOT NULL,"
        "body TEXT NOT NULL,"
        "updatedAt INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS alarms ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "label TEXT NOT NULL DEFAULT 'Alarm',"
        "timeHm TEXT NOT NULL DEFAULT '07:00',"
        "isEnabled INTEGER NOT NULL DEFAULT 0,"
        "repeatDaily INTEGER NOT NULL DEFAULT 1,"
        "ringtone TEXT NOT NULL DEFAULT 'Nokia Tune',"
        "repeatDaysMask INTEGER NOT NULL DEFAULT 0,"
        "vibrate INTEGER NOT NULL DEFAULT 1"
        ");"
        "CREATE TABLE IF NOT EXISTS bookmarks ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "title TEXT NOT NULL,"
        "url TEXT NOT NULL,"
        "folder TEXT NOT NULL DEFAULT 'Bookmarks',"
        "createdAt INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS browser_downloads ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "fileName TEXT NOT NULL,"
        "url TEXT NOT NULL,"
        "mimeType TEXT NOT NULL DEFAULT 'application/octet-stream',"
        "sizeBytes INTEGER NOT NULL DEFAULT 0,"
        "progressPercent INTEGER NOT NULL DEFAULT 0,"
        "status TEXT NOT NULL DEFAULT 'DOWNLOADING',"
        "localPath TEXT NOT NULL DEFAULT '',"
        "createdAt INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS j2me_apps ("
        "id TEXT PRIMARY KEY NOT NULL,"
        "name TEXT NOT NULL,"
        "vendor TEXT NOT NULL,"
        "version TEXT NOT NULL,"
        "jarName TEXT NOT NULL,"
        "jadMeta TEXT NOT NULL,"
        "sizeKb INTEGER NOT NULL,"
        "description TEXT NOT NULL,"
        "midletClass TEXT NOT NULL,"
        "category TEXT NOT NULL DEFAULT 'Games',"
        "isBuiltIn INTEGER NOT NULL DEFAULT 0,"
        "isInstalled INTEGER NOT NULL DEFAULT 1,"
        "rmsJson TEXT NOT NULL DEFAULT '{}'"
        ");"
        "CREATE TABLE IF NOT EXISTS permission_records ("
        "appId TEXT NOT NULL,"
        "permission TEXT NOT NULL,"
        "decision TEXT NOT NULL,"
        "updatedAt INTEGER NOT NULL,"
        "PRIMARY KEY(appId, permission)"
        ");"
        "CREATE TABLE IF NOT EXISTS permission_logs ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "appId TEXT NOT NULL,"
        "appName TEXT NOT NULL,"
        "permission TEXT NOT NULL,"
        "decision TEXT NOT NULL,"
        "timestamp INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS settings ("
        "key TEXT PRIMARY KEY NOT NULL,"
        "value TEXT NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS playlists ("
        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,"
        "name TEXT NOT NULL,"
        "createdAt INTEGER NOT NULL"
        ");"
        "CREATE TABLE IF NOT EXISTS playlist_tracks ("
        "playlistId INTEGER NOT NULL,"
        "fileId INTEGER NOT NULL,"
        "sortOrder INTEGER NOT NULL DEFAULT 0,"
        "addedAt INTEGER NOT NULL,"
        "PRIMARY KEY(playlistId, fileId)"
        ");"
        "CREATE TABLE IF NOT EXISTS fm_presets ("
        "freqKhz INTEGER PRIMARY KEY NOT NULL,"
        "name TEXT NOT NULL,"
        "streamUrl TEXT NOT NULL DEFAULT '',"
        "updatedAt INTEGER NOT NULL DEFAULT 0"
        ");";
    return execUnlocked(kSchemaSql);
}

bool NokiaDatabase::queryUserVersionUnlocked(int32_t& outVersion) const {
    outVersion = 0;
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "PRAGMA user_version;", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    if (sqlite3_step(g.stmt) != SQLITE_ROW) {
        return false;
    }
    outVersion = sqlite3_column_int(g.stmt, 0);
    return true;
}

bool NokiaDatabase::migrateSchemaUnlocked(int32_t fromVersion, int32_t toVersion) {
    if (db_ == nullptr || fromVersion < 0 || fromVersion > toVersion) return false;
    if (!execUnlocked("BEGIN IMMEDIATE;")) {
        return false;
    }

    if (!createSchemaUnlocked()) {
        const std::string err = lastError_;
        execUnlocked("ROLLBACK;");
        lastError_ = err;
        return false;
    }

    // Baseline is v1 (kSchemaVersion == 1).
    // Future schema bumps (v2, v3, ...) execute ordered ALTER TABLE statements here:
    // if (fromVersion < 2) { if (!execUnlocked("ALTER TABLE ...;")) { ... ROLLBACK ... } }

    const std::string verSql = "PRAGMA user_version=" + std::to_string(toVersion) + ";";
    if (!execUnlocked(verSql.c_str())) {
        const std::string err = lastError_;
        execUnlocked("ROLLBACK;");
        lastError_ = err;
        return false;
    }
    if (!execUnlocked("COMMIT;")) {
        const std::string err = lastError_;
        execUnlocked("ROLLBACK;");
        lastError_ = err;
        return false;
    }
    return true;
}

bool NokiaDatabase::open(const std::string& dbPath) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ != nullptr) {
        sqlite3_close_v2(db_);
        db_ = nullptr;
    }
    const std::string target = dbPath.empty() ? ":memory:" : dbPath;
    const int flags = SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE | SQLITE_OPEN_FULLMUTEX;
    const int rc = sqlite3_open_v2(target.c_str(), &db_, flags, nullptr);
    if (rc != SQLITE_OK || db_ == nullptr) {
        lastError_ = db_ != nullptr ? sqlite3_errmsg(db_) : sqlite3_errstr(rc);
        if (db_ != nullptr) {
            sqlite3_close_v2(db_);
            db_ = nullptr;
        }
        return false;
    }
    dbPath_ = target;
    sqlite3_busy_timeout(db_, 3000);
    if (target != ":memory:") {
        execUnlocked("PRAGMA journal_mode=WAL;");
        execUnlocked("PRAGMA synchronous=NORMAL;");
    }
    execUnlocked("PRAGMA foreign_keys=ON;");

    int32_t curVersion = 0;
    if (!queryUserVersionUnlocked(curVersion)) {
        setLastErrorUnlocked();
        sqlite3_close_v2(db_);
        db_ = nullptr;
        dbPath_.clear();
        return false;
    }
    if (curVersion < 0 || curVersion > kSchemaVersion) {
        lastError_ = "Database schema version mismatch: found v" +
            std::to_string(curVersion) + ", expected <= v" +
            std::to_string(kSchemaVersion);
        sqlite3_close_v2(db_);
        db_ = nullptr;
        dbPath_.clear();
        return false;
    }
    if (curVersion < kSchemaVersion) {
        if (!migrateSchemaUnlocked(curVersion, kSchemaVersion)) {
            sqlite3_close_v2(db_);
            db_ = nullptr;
            dbPath_.clear();
            return false;
        }
    } else if (!createSchemaUnlocked()) {
        sqlite3_close_v2(db_);
        db_ = nullptr;
        dbPath_.clear();
        return false;
    }
    lastError_.clear();
    return true;
}

void NokiaDatabase::close() {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ != nullptr) {
        sqlite3_close_v2(db_);
        db_ = nullptr;
    }
    dbPath_.clear();
}

bool NokiaDatabase::isOpen() const {
    std::lock_guard<std::mutex> lock(mu_);
    return db_ != nullptr;
}

int32_t NokiaDatabase::schemaVersion() const {
    std::lock_guard<std::mutex> lock(mu_);
    int32_t ver = 0;
    if (!queryUserVersionUnlocked(ver)) return 0;
    return ver;
}

std::string NokiaDatabase::dbPath() const {
    std::lock_guard<std::mutex> lock(mu_);
    return dbPath_;
}

std::string NokiaDatabase::lastError() const {
    std::lock_guard<std::mutex> lock(mu_);
    return lastError_;
}

// ==================== Contacts ====================

std::vector<DbContact> NokiaDatabase::listContacts() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbContact> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,name,phone,phone2,email,groupName,speedDialKey,storage,extraPhonesJson FROM contacts ORDER BY name COLLATE NOCASE ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbContact c;
        c.id = sqlite3_column_int64(g.stmt, 0);
        c.name = colText(g.stmt, 1);
        c.phone = colText(g.stmt, 2);
        c.phone2 = colText(g.stmt, 3);
        c.email = colText(g.stmt, 4);
        c.groupName = colText(g.stmt, 5);
        if (sqlite3_column_type(g.stmt, 6) != SQLITE_NULL) {
            c.speedDialKey = sqlite3_column_int(g.stmt, 6);
        }
        c.storage = colText(g.stmt, 7);
        c.extraPhonesJson = colText(g.stmt, 8);
        out.push_back(std::move(c));
    }
    return out;
}

int64_t NokiaDatabase::saveContact(const DbContact& contact) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (contact.id <= 0) {
        if (sqlite3_prepare_v2(db_, "INSERT INTO contacts(name,phone,phone2,email,groupName,speedDialKey,storage,extraPhonesJson) VALUES(?,?,?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
            setLastErrorUnlocked();
            return -1;
        }
        bindText(g.stmt, 1, contact.name);
        bindText(g.stmt, 2, contact.phone);
        bindText(g.stmt, 3, contact.phone2);
        bindText(g.stmt, 4, contact.email);
        bindText(g.stmt, 5, contact.groupName);
        if (contact.speedDialKey.has_value()) sqlite3_bind_int(g.stmt, 6, *contact.speedDialKey);
        else sqlite3_bind_null(g.stmt, 6);
        bindText(g.stmt, 7, contact.storage);
        bindText(g.stmt, 8, contact.extraPhonesJson);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) {
            setLastErrorUnlocked();
            return -1;
        }
        return sqlite3_last_insert_rowid(db_);
    } else {
        if (sqlite3_prepare_v2(db_, "UPDATE contacts SET name=?,phone=?,phone2=?,email=?,groupName=?,speedDialKey=?,storage=?,extraPhonesJson=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) {
            setLastErrorUnlocked();
            return -1;
        }
        bindText(g.stmt, 1, contact.name);
        bindText(g.stmt, 2, contact.phone);
        bindText(g.stmt, 3, contact.phone2);
        bindText(g.stmt, 4, contact.email);
        bindText(g.stmt, 5, contact.groupName);
        if (contact.speedDialKey.has_value()) sqlite3_bind_int(g.stmt, 6, *contact.speedDialKey);
        else sqlite3_bind_null(g.stmt, 6);
        bindText(g.stmt, 7, contact.storage);
        bindText(g.stmt, 8, contact.extraPhonesJson);
        sqlite3_bind_int64(g.stmt, 9, contact.id);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) {
            setLastErrorUnlocked();
            return -1;
        }
        return contact.id;
    }
}

bool NokiaDatabase::deleteContact(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM contacts WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearContacts() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM contacts;");
}

// ==================== Messages ====================

std::vector<DbMessage> NokiaDatabase::listMessages() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbMessage> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(
            db_,
            "SELECT id,folder,senderOrRecipient,subject,body,timestamp,isRead,type,"
            "attachmentPath,attachmentName,attachmentMime,attachmentSizeKb,"
            "deliveryStatus,simSlot,attachmentsJson,recipientStatusesJson "
            "FROM messages ORDER BY timestamp DESC, id DESC",
            -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbMessage m;
        m.id = sqlite3_column_int64(g.stmt, 0);
        m.folder = colText(g.stmt, 1);
        m.senderOrRecipient = colText(g.stmt, 2);
        m.subject = colText(g.stmt, 3);
        m.body = colText(g.stmt, 4);
        m.timestamp = sqlite3_column_int64(g.stmt, 5);
        m.isRead = sqlite3_column_int(g.stmt, 6) != 0;
        m.type = colText(g.stmt, 7);
        m.attachmentPath = colText(g.stmt, 8);
        m.attachmentName = colText(g.stmt, 9);
        m.attachmentMime = colText(g.stmt, 10);
        m.attachmentSizeKb = sqlite3_column_int(g.stmt, 11);
        m.deliveryStatus = colText(g.stmt, 12);
        m.simSlot = colText(g.stmt, 13);
        m.attachmentsJson = colText(g.stmt, 14);
        m.recipientStatusesJson = colText(g.stmt, 15);
        out.push_back(std::move(m));
    }
    return out;
}

int64_t NokiaDatabase::insertMessage(const DbMessage& msg) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(
            db_,
            "INSERT INTO messages(folder,senderOrRecipient,subject,body,timestamp,isRead,type,"
            "attachmentPath,attachmentName,attachmentMime,attachmentSizeKb,"
            "deliveryStatus,simSlot,attachmentsJson,recipientStatusesJson) "
            "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            -1, &g.stmt, nullptr) != SQLITE_OK) {
        setLastErrorUnlocked();
        return -1;
    }
    bindText(g.stmt, 1, msg.folder);
    bindText(g.stmt, 2, msg.senderOrRecipient);
    bindText(g.stmt, 3, msg.subject);
    bindText(g.stmt, 4, msg.body);
    sqlite3_bind_int64(g.stmt, 5, msg.timestamp);
    sqlite3_bind_int(g.stmt, 6, msg.isRead ? 1 : 0);
    bindText(g.stmt, 7, msg.type);
    bindText(g.stmt, 8, msg.attachmentPath);
    bindText(g.stmt, 9, msg.attachmentName);
    bindText(g.stmt, 10, msg.attachmentMime);
    sqlite3_bind_int(g.stmt, 11, msg.attachmentSizeKb);
    bindText(g.stmt, 12, msg.deliveryStatus);
    bindText(g.stmt, 13, msg.simSlot);
    bindText(g.stmt, 14, msg.attachmentsJson);
    bindText(g.stmt, 15, msg.recipientStatusesJson);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) {
        setLastErrorUnlocked();
        return -1;
    }
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::updateMessage(const DbMessage& msg) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || msg.id <= 0) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(
            db_,
            "UPDATE messages SET folder=?,senderOrRecipient=?,subject=?,body=?,timestamp=?,isRead=?,type=?,"
            "attachmentPath=?,attachmentName=?,attachmentMime=?,attachmentSizeKb=?,"
            "deliveryStatus=?,simSlot=?,attachmentsJson=?,recipientStatusesJson=? WHERE id=?",
            -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, msg.folder);
    bindText(g.stmt, 2, msg.senderOrRecipient);
    bindText(g.stmt, 3, msg.subject);
    bindText(g.stmt, 4, msg.body);
    sqlite3_bind_int64(g.stmt, 5, msg.timestamp);
    sqlite3_bind_int(g.stmt, 6, msg.isRead ? 1 : 0);
    bindText(g.stmt, 7, msg.type);
    bindText(g.stmt, 8, msg.attachmentPath);
    bindText(g.stmt, 9, msg.attachmentName);
    bindText(g.stmt, 10, msg.attachmentMime);
    sqlite3_bind_int(g.stmt, 11, msg.attachmentSizeKb);
    bindText(g.stmt, 12, msg.deliveryStatus);
    bindText(g.stmt, 13, msg.simSlot);
    bindText(g.stmt, 14, msg.attachmentsJson);
    bindText(g.stmt, 15, msg.recipientStatusesJson);
    sqlite3_bind_int64(g.stmt, 16, msg.id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deleteMessage(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM messages WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearMessageFolder(const std::string& folder) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM messages WHERE folder=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, folder);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::markMessageRead(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "UPDATE messages SET isRead=1 WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllMessages() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM messages;");
}

// ==================== Call Logs ====================

std::vector<DbCallLog> NokiaDatabase::listCallLogs() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbCallLog> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,name,number,type,timestamp,durationSeconds FROM call_logs ORDER BY timestamp DESC, id DESC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbCallLog c;
        c.id = sqlite3_column_int64(g.stmt, 0);
        c.name = colText(g.stmt, 1);
        c.number = colText(g.stmt, 2);
        c.type = colText(g.stmt, 3);
        c.timestamp = sqlite3_column_int64(g.stmt, 4);
        c.durationSeconds = sqlite3_column_int(g.stmt, 5);
        out.push_back(std::move(c));
    }
    return out;
}

int64_t NokiaDatabase::insertCallLog(const DbCallLog& log) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO call_logs(name,number,type,timestamp,durationSeconds) VALUES(?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return -1;
    }
    bindText(g.stmt, 1, log.name);
    bindText(g.stmt, 2, log.number);
    bindText(g.stmt, 3, log.type);
    sqlite3_bind_int64(g.stmt, 4, log.timestamp);
    sqlite3_bind_int(g.stmt, 5, log.durationSeconds);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::deleteCallLog(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM call_logs WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearCallLogs(const std::string& typeFilter) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    if (typeFilter.empty()) return execUnlocked("DELETE FROM call_logs;");
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM call_logs WHERE type=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, typeFilter);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

// ==================== Files ====================

std::vector<DbFileItem> NokiaDatabase::listFiles() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbFileItem> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,name,folder,storage,mimeType,sizeKb,resourceKey,contentText,createdAt FROM files ORDER BY createdAt DESC, id DESC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbFileItem f;
        f.id = sqlite3_column_int64(g.stmt, 0);
        f.name = colText(g.stmt, 1);
        f.folder = colText(g.stmt, 2);
        f.storage = colText(g.stmt, 3);
        f.mimeType = colText(g.stmt, 4);
        f.sizeKb = sqlite3_column_int(g.stmt, 5);
        f.resourceKey = colText(g.stmt, 6);
        f.contentText = colText(g.stmt, 7);
        f.createdAt = sqlite3_column_int64(g.stmt, 8);
        out.push_back(std::move(f));
    }
    return out;
}

int64_t NokiaDatabase::insertFile(const DbFileItem& file) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO files(name,folder,storage,mimeType,sizeKb,resourceKey,contentText,createdAt) VALUES(?,?,?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return -1;
    }
    bindText(g.stmt, 1, file.name);
    bindText(g.stmt, 2, file.folder);
    bindText(g.stmt, 3, file.storage);
    bindText(g.stmt, 4, file.mimeType);
    sqlite3_bind_int(g.stmt, 5, file.sizeKb);
    bindText(g.stmt, 6, file.resourceKey);
    bindText(g.stmt, 7, file.contentText);
    sqlite3_bind_int64(g.stmt, 8, file.createdAt);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::updateFile(const DbFileItem& file) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || file.id <= 0) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "UPDATE files SET name=?,folder=?,storage=?,mimeType=?,sizeKb=?,resourceKey=?,contentText=?,createdAt=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, file.name);
    bindText(g.stmt, 2, file.folder);
    bindText(g.stmt, 3, file.storage);
    bindText(g.stmt, 4, file.mimeType);
    sqlite3_bind_int(g.stmt, 5, file.sizeKb);
    bindText(g.stmt, 6, file.resourceKey);
    bindText(g.stmt, 7, file.contentText);
    sqlite3_bind_int64(g.stmt, 8, file.createdAt);
    sqlite3_bind_int64(g.stmt, 9, file.id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deleteFile(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    {
        StmtGuard pt;
        if (sqlite3_prepare_v2(db_, "DELETE FROM playlist_tracks WHERE fileId=?", -1, &pt.stmt, nullptr) == SQLITE_OK) {
            sqlite3_bind_int64(pt.stmt, 1, id);
            sqlite3_step(pt.stmt);
        }
    }
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM files WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllFiles() {
    std::lock_guard<std::mutex> lock(mu_);
    execUnlocked("DELETE FROM playlist_tracks;");
    return execUnlocked("DELETE FROM files;");
}

// ==================== Calendar ====================

std::vector<DbCalendarEvent> NokiaDatabase::listCalendarEvents() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbCalendarEvent> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,title,note,dateIso,timeHm,type,isDone FROM calendar_events ORDER BY dateIso ASC, timeHm ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbCalendarEvent e;
        e.id = sqlite3_column_int64(g.stmt, 0);
        e.title = colText(g.stmt, 1);
        e.note = colText(g.stmt, 2);
        e.dateIso = colText(g.stmt, 3);
        e.timeHm = colText(g.stmt, 4);
        e.type = colText(g.stmt, 5);
        e.isDone = sqlite3_column_int(g.stmt, 6) != 0;
        out.push_back(std::move(e));
    }
    return out;
}

int64_t NokiaDatabase::saveCalendarEvent(const DbCalendarEvent& ev) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (ev.id <= 0) {
        if (sqlite3_prepare_v2(db_, "INSERT INTO calendar_events(title,note,dateIso,timeHm,type,isDone) VALUES(?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, ev.title);
        bindText(g.stmt, 2, ev.note);
        bindText(g.stmt, 3, ev.dateIso);
        bindText(g.stmt, 4, ev.timeHm);
        bindText(g.stmt, 5, ev.type);
        sqlite3_bind_int(g.stmt, 6, ev.isDone ? 1 : 0);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return sqlite3_last_insert_rowid(db_);
    } else {
        if (sqlite3_prepare_v2(db_, "UPDATE calendar_events SET title=?,note=?,dateIso=?,timeHm=?,type=?,isDone=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, ev.title);
        bindText(g.stmt, 2, ev.note);
        bindText(g.stmt, 3, ev.dateIso);
        bindText(g.stmt, 4, ev.timeHm);
        bindText(g.stmt, 5, ev.type);
        sqlite3_bind_int(g.stmt, 6, ev.isDone ? 1 : 0);
        sqlite3_bind_int64(g.stmt, 7, ev.id);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return ev.id;
    }
}

bool NokiaDatabase::deleteCalendarEvent(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM calendar_events WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllCalendarEvents() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM calendar_events;");
}

// ==================== Notes ====================

std::vector<DbNote> NokiaDatabase::listNotes() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbNote> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,title,body,updatedAt FROM notes ORDER BY updatedAt DESC, id DESC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbNote n;
        n.id = sqlite3_column_int64(g.stmt, 0);
        n.title = colText(g.stmt, 1);
        n.body = colText(g.stmt, 2);
        n.updatedAt = sqlite3_column_int64(g.stmt, 3);
        out.push_back(std::move(n));
    }
    return out;
}

int64_t NokiaDatabase::saveNote(const DbNote& note) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (note.id <= 0) {
        if (sqlite3_prepare_v2(db_, "INSERT INTO notes(title,body,updatedAt) VALUES(?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, note.title);
        bindText(g.stmt, 2, note.body);
        sqlite3_bind_int64(g.stmt, 3, note.updatedAt);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return sqlite3_last_insert_rowid(db_);
    } else {
        if (sqlite3_prepare_v2(db_, "UPDATE notes SET title=?,body=?,updatedAt=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, note.title);
        bindText(g.stmt, 2, note.body);
        sqlite3_bind_int64(g.stmt, 3, note.updatedAt);
        sqlite3_bind_int64(g.stmt, 4, note.id);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return note.id;
    }
}

bool NokiaDatabase::deleteNote(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM notes WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllNotes() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM notes;");
}

// ==================== Alarms ====================

std::vector<DbAlarm> NokiaDatabase::listAlarms() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbAlarm> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,label,timeHm,isEnabled,repeatDaily,ringtone,repeatDaysMask,vibrate FROM alarms ORDER BY id ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbAlarm a;
        a.id = sqlite3_column_int64(g.stmt, 0);
        a.label = colText(g.stmt, 1);
        a.timeHm = colText(g.stmt, 2);
        a.isEnabled = sqlite3_column_int(g.stmt, 3) != 0;
        a.repeatDaily = sqlite3_column_int(g.stmt, 4) != 0;
        a.ringtone = colText(g.stmt, 5);
        a.repeatDaysMask = sqlite3_column_int(g.stmt, 6);
        a.vibrate = sqlite3_column_int(g.stmt, 7) != 0;
        out.push_back(std::move(a));
    }
    return out;
}

int64_t NokiaDatabase::saveAlarm(const DbAlarm& alarm) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (alarm.id <= 0) {
        if (sqlite3_prepare_v2(db_, "INSERT INTO alarms(label,timeHm,isEnabled,repeatDaily,ringtone,repeatDaysMask,vibrate) VALUES(?,?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, alarm.label);
        bindText(g.stmt, 2, alarm.timeHm);
        sqlite3_bind_int(g.stmt, 3, alarm.isEnabled ? 1 : 0);
        sqlite3_bind_int(g.stmt, 4, alarm.repeatDaily ? 1 : 0);
        bindText(g.stmt, 5, alarm.ringtone);
        sqlite3_bind_int(g.stmt, 6, alarm.repeatDaysMask);
        sqlite3_bind_int(g.stmt, 7, alarm.vibrate ? 1 : 0);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return sqlite3_last_insert_rowid(db_);
    } else {
        if (sqlite3_prepare_v2(db_, "UPDATE alarms SET label=?,timeHm=?,isEnabled=?,repeatDaily=?,ringtone=?,repeatDaysMask=?,vibrate=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
        bindText(g.stmt, 1, alarm.label);
        bindText(g.stmt, 2, alarm.timeHm);
        sqlite3_bind_int(g.stmt, 3, alarm.isEnabled ? 1 : 0);
        sqlite3_bind_int(g.stmt, 4, alarm.repeatDaily ? 1 : 0);
        bindText(g.stmt, 5, alarm.ringtone);
        sqlite3_bind_int(g.stmt, 6, alarm.repeatDaysMask);
        sqlite3_bind_int(g.stmt, 7, alarm.vibrate ? 1 : 0);
        sqlite3_bind_int64(g.stmt, 8, alarm.id);
        if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
        return alarm.id;
    }
}

bool NokiaDatabase::deleteAlarm(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM alarms WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllAlarms() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM alarms;");
}

// ==================== Bookmarks ====================

std::vector<DbBookmark> NokiaDatabase::listBookmarks() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbBookmark> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,title,url,folder,createdAt FROM bookmarks ORDER BY createdAt DESC, id DESC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbBookmark b;
        b.id = sqlite3_column_int64(g.stmt, 0);
        b.title = colText(g.stmt, 1);
        b.url = colText(g.stmt, 2);
        b.folder = colText(g.stmt, 3);
        b.createdAt = sqlite3_column_int64(g.stmt, 4);
        out.push_back(std::move(b));
    }
    return out;
}

int64_t NokiaDatabase::insertBookmark(const DbBookmark& bm) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO bookmarks(title,url,folder,createdAt) VALUES(?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
    bindText(g.stmt, 1, bm.title);
    bindText(g.stmt, 2, bm.url);
    bindText(g.stmt, 3, bm.folder);
    sqlite3_bind_int64(g.stmt, 4, bm.createdAt);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::deleteBookmark(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM bookmarks WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearBookmarksFolder(const std::string& folder) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM bookmarks WHERE folder=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, folder);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllBookmarks() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM bookmarks;");
}

// ==================== Browser Downloads ====================

std::vector<DbBrowserDownload> NokiaDatabase::listBrowserDownloads() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbBrowserDownload> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,fileName,url,mimeType,sizeBytes,progressPercent,status,localPath,createdAt FROM browser_downloads ORDER BY createdAt DESC, id DESC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbBrowserDownload d;
        d.id = sqlite3_column_int64(g.stmt, 0);
        d.fileName = colText(g.stmt, 1);
        d.url = colText(g.stmt, 2);
        d.mimeType = colText(g.stmt, 3);
        d.sizeBytes = sqlite3_column_int64(g.stmt, 4);
        d.progressPercent = sqlite3_column_int(g.stmt, 5);
        d.status = colText(g.stmt, 6);
        d.localPath = colText(g.stmt, 7);
        d.createdAt = sqlite3_column_int64(g.stmt, 8);
        out.push_back(std::move(d));
    }
    return out;
}

int64_t NokiaDatabase::insertBrowserDownload(const DbBrowserDownload& dl) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO browser_downloads(fileName,url,mimeType,sizeBytes,progressPercent,status,localPath,createdAt) VALUES(?,?,?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return -1;
    }
    bindText(g.stmt, 1, dl.fileName);
    bindText(g.stmt, 2, dl.url);
    bindText(g.stmt, 3, dl.mimeType);
    sqlite3_bind_int64(g.stmt, 4, dl.sizeBytes);
    sqlite3_bind_int(g.stmt, 5, dl.progressPercent);
    bindText(g.stmt, 6, dl.status);
    bindText(g.stmt, 7, dl.localPath);
    sqlite3_bind_int64(g.stmt, 8, dl.createdAt);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::updateBrowserDownload(const DbBrowserDownload& dl) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || dl.id <= 0) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "UPDATE browser_downloads SET fileName=?,url=?,mimeType=?,sizeBytes=?,progressPercent=?,status=?,localPath=?,createdAt=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, dl.fileName);
    bindText(g.stmt, 2, dl.url);
    bindText(g.stmt, 3, dl.mimeType);
    sqlite3_bind_int64(g.stmt, 4, dl.sizeBytes);
    sqlite3_bind_int(g.stmt, 5, dl.progressPercent);
    bindText(g.stmt, 6, dl.status);
    bindText(g.stmt, 7, dl.localPath);
    sqlite3_bind_int64(g.stmt, 8, dl.createdAt);
    sqlite3_bind_int64(g.stmt, 9, dl.id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deleteBrowserDownload(int64_t id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM browser_downloads WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllBrowserDownloads() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM browser_downloads;");
}

// ==================== J2ME Apps ====================

std::vector<DbJ2meApp> NokiaDatabase::listJ2meApps() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbJ2meApp> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,name,vendor,version,jarName,jadMeta,sizeKb,description,midletClass,category,isBuiltIn,isInstalled,rmsJson FROM j2me_apps ORDER BY name ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbJ2meApp a;
        a.id = colText(g.stmt, 0);
        a.name = colText(g.stmt, 1);
        a.vendor = colText(g.stmt, 2);
        a.version = colText(g.stmt, 3);
        a.jarName = colText(g.stmt, 4);
        a.jadMeta = colText(g.stmt, 5);
        a.sizeKb = sqlite3_column_int(g.stmt, 6);
        a.description = colText(g.stmt, 7);
        a.midletClass = colText(g.stmt, 8);
        a.category = colText(g.stmt, 9);
        a.isBuiltIn = sqlite3_column_int(g.stmt, 10) != 0;
        a.isInstalled = sqlite3_column_int(g.stmt, 11) != 0;
        a.rmsJson = colText(g.stmt, 12);
        out.push_back(std::move(a));
    }
    return out;
}

bool NokiaDatabase::saveJ2meApp(const DbJ2meApp& app) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || app.id.empty()) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT OR REPLACE INTO j2me_apps(id,name,vendor,version,jarName,jadMeta,sizeKb,description,midletClass,category,isBuiltIn,isInstalled,rmsJson) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, app.id);
    bindText(g.stmt, 2, app.name);
    bindText(g.stmt, 3, app.vendor);
    bindText(g.stmt, 4, app.version);
    bindText(g.stmt, 5, app.jarName);
    bindText(g.stmt, 6, app.jadMeta);
    sqlite3_bind_int(g.stmt, 7, app.sizeKb);
    bindText(g.stmt, 8, app.description);
    bindText(g.stmt, 9, app.midletClass);
    bindText(g.stmt, 10, app.category);
    sqlite3_bind_int(g.stmt, 11, app.isBuiltIn ? 1 : 0);
    sqlite3_bind_int(g.stmt, 12, app.isInstalled ? 1 : 0);
    bindText(g.stmt, 13, app.rmsJson);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deleteJ2meApp(const std::string& id) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM j2me_apps WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::updateJ2meRms(const std::string& id, const std::string& rmsJson) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "UPDATE j2me_apps SET rmsJson=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, rmsJson);
    bindText(g.stmt, 2, id);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearAllJ2meApps() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM j2me_apps;");
}

// ==================== Permissions ====================

std::vector<DbPermissionRecord> NokiaDatabase::listPermissionRecords() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbPermissionRecord> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT appId,permission,decision,updatedAt FROM permission_records", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbPermissionRecord r;
        r.appId = colText(g.stmt, 0);
        r.permission = colText(g.stmt, 1);
        r.decision = colText(g.stmt, 2);
        r.updatedAt = sqlite3_column_int64(g.stmt, 3);
        out.push_back(std::move(r));
    }
    return out;
}

bool NokiaDatabase::upsertPermissionRecord(const DbPermissionRecord& rec) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || rec.appId.empty() || rec.permission.empty()) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT OR REPLACE INTO permission_records(appId,permission,decision,updatedAt) VALUES(?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, rec.appId);
    bindText(g.stmt, 2, rec.permission);
    bindText(g.stmt, 3, rec.decision);
    sqlite3_bind_int64(g.stmt, 4, rec.updatedAt);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::resetPermissionsForApp(const std::string& appId) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM permission_records WHERE appId=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, appId);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::resetAllPermissions() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM permission_records;");
}

std::vector<DbPermissionLog> NokiaDatabase::listPermissionLogs() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbPermissionLog> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,appId,appName,permission,decision,timestamp FROM permission_logs ORDER BY timestamp DESC LIMIT 100", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbPermissionLog l;
        l.id = sqlite3_column_int64(g.stmt, 0);
        l.appId = colText(g.stmt, 1);
        l.appName = colText(g.stmt, 2);
        l.permission = colText(g.stmt, 3);
        l.decision = colText(g.stmt, 4);
        l.timestamp = sqlite3_column_int64(g.stmt, 5);
        out.push_back(std::move(l));
    }
    return out;
}

int64_t NokiaDatabase::insertPermissionLog(const DbPermissionLog& log) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO permission_logs(appId,appName,permission,decision,timestamp) VALUES(?,?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return -1;
    }
    bindText(g.stmt, 1, log.appId);
    bindText(g.stmt, 2, log.appName);
    bindText(g.stmt, 3, log.permission);
    bindText(g.stmt, 4, log.decision);
    sqlite3_bind_int64(g.stmt, 5, log.timestamp);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::clearPermissionLogs() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM permission_logs;");
}

// ==================== Settings ====================

std::map<std::string, std::string> NokiaDatabase::listSettings() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::map<std::string, std::string> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT key,value FROM settings", -1, &g.stmt, nullptr) != SQLITE_OK) return out;
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        out[colText(g.stmt, 0)] = colText(g.stmt, 1);
    }
    return out;
}

std::string NokiaDatabase::getSetting(const std::string& key, const std::string& defaultValue) const {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || key.empty()) return defaultValue;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT value FROM settings WHERE key=?", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return defaultValue;
    }
    bindText(g.stmt, 1, key);
    if (sqlite3_step(g.stmt) == SQLITE_ROW) {
        return colText(g.stmt, 0);
    }
    return defaultValue;
}

bool NokiaDatabase::setSetting(const std::string& key, const std::string& value) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || key.empty()) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT OR REPLACE INTO settings(key,value) VALUES(?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    bindText(g.stmt, 1, key);
    bindText(g.stmt, 2, value);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearSettings() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM settings;");
}

// ==================== Playlists ====================

std::vector<DbPlaylist> NokiaDatabase::listPlaylists() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbPlaylist> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT id,name,createdAt FROM playlists ORDER BY createdAt ASC, id ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbPlaylist p;
        p.id = sqlite3_column_int64(g.stmt, 0);
        p.name = colText(g.stmt, 1);
        p.createdAt = sqlite3_column_int64(g.stmt, 2);
        out.push_back(std::move(p));
    }
    return out;
}

std::vector<DbPlaylistTrack> NokiaDatabase::listPlaylistTracks() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbPlaylistTrack> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT playlistId,fileId,sortOrder,addedAt FROM playlist_tracks ORDER BY sortOrder ASC, addedAt ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbPlaylistTrack t;
        t.playlistId = sqlite3_column_int64(g.stmt, 0);
        t.fileId = sqlite3_column_int64(g.stmt, 1);
        t.sortOrder = sqlite3_column_int(g.stmt, 2);
        t.addedAt = sqlite3_column_int64(g.stmt, 3);
        out.push_back(std::move(t));
    }
    return out;
}

int64_t NokiaDatabase::createPlaylist(const std::string& name, int64_t createdAt) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return -1;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT INTO playlists(name,createdAt) VALUES(?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) return -1;
    const std::string clean = name.empty() ? "Playlist" : name;
    bindText(g.stmt, 1, clean);
    sqlite3_bind_int64(g.stmt, 2, createdAt);
    if (sqlite3_step(g.stmt) != SQLITE_DONE) return -1;
    return sqlite3_last_insert_rowid(db_);
}

bool NokiaDatabase::renamePlaylist(int64_t playlistId, const std::string& newName) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr || newName.empty()) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "UPDATE playlists SET name=? WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    bindText(g.stmt, 1, newName);
    sqlite3_bind_int64(g.stmt, 2, playlistId);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deletePlaylist(int64_t playlistId) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    {
        StmtGuard t;
        if (sqlite3_prepare_v2(db_, "DELETE FROM playlist_tracks WHERE playlistId=?", -1, &t.stmt, nullptr) == SQLITE_OK) {
            sqlite3_bind_int64(t.stmt, 1, playlistId);
            sqlite3_step(t.stmt);
        }
    }
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM playlists WHERE id=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int64(g.stmt, 1, playlistId);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::addTrackToPlaylist(int64_t playlistId, int64_t fileId, int32_t sortOrder, int64_t addedAt) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT OR IGNORE INTO playlist_tracks(playlistId,fileId,sortOrder,addedAt) VALUES(?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    sqlite3_bind_int64(g.stmt, 1, playlistId);
    sqlite3_bind_int64(g.stmt, 2, fileId);
    sqlite3_bind_int(g.stmt, 3, sortOrder);
    sqlite3_bind_int64(g.stmt, 4, addedAt);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::removeTrackFromPlaylist(int64_t playlistId, int64_t fileId) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM playlist_tracks WHERE playlistId=? AND fileId=?", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    sqlite3_bind_int64(g.stmt, 1, playlistId);
    sqlite3_bind_int64(g.stmt, 2, fileId);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

// ==================== FM Presets ====================

std::vector<DbFmPreset> NokiaDatabase::listFmPresets() const {
    std::lock_guard<std::mutex> lock(mu_);
    std::vector<DbFmPreset> out;
    if (db_ == nullptr) return out;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "SELECT freqKhz,name,streamUrl,updatedAt FROM fm_presets ORDER BY freqKhz ASC", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return out;
    }
    while (sqlite3_step(g.stmt) == SQLITE_ROW) {
        DbFmPreset p;
        p.freqKhz = sqlite3_column_int(g.stmt, 0);
        p.name = colText(g.stmt, 1);
        p.streamUrl = colText(g.stmt, 2);
        p.updatedAt = sqlite3_column_int64(g.stmt, 3);
        out.push_back(std::move(p));
    }
    return out;
}

bool NokiaDatabase::upsertFmPreset(const DbFmPreset& preset) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "INSERT OR REPLACE INTO fm_presets(freqKhz,name,streamUrl,updatedAt) VALUES(?,?,?,?)", -1, &g.stmt, nullptr) != SQLITE_OK) {
        return false;
    }
    sqlite3_bind_int(g.stmt, 1, preset.freqKhz);
    bindText(g.stmt, 2, preset.name);
    bindText(g.stmt, 3, preset.streamUrl);
    sqlite3_bind_int64(g.stmt, 4, preset.updatedAt);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::deleteFmPreset(int32_t freqKhz) {
    std::lock_guard<std::mutex> lock(mu_);
    if (db_ == nullptr) return false;
    StmtGuard g;
    if (sqlite3_prepare_v2(db_, "DELETE FROM fm_presets WHERE freqKhz=?", -1, &g.stmt, nullptr) != SQLITE_OK) return false;
    sqlite3_bind_int(g.stmt, 1, freqKhz);
    return sqlite3_step(g.stmt) == SQLITE_DONE;
}

bool NokiaDatabase::clearFmPresets() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked("DELETE FROM fm_presets;");
}

// ==================== Factory Resets ====================

bool NokiaDatabase::resetFactorySettings() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked(
        "DELETE FROM settings;"
        "DELETE FROM permission_records;"
        "DELETE FROM permission_logs;"
    );
}

bool NokiaDatabase::resetFactoryAll() {
    std::lock_guard<std::mutex> lock(mu_);
    return execUnlocked(
        "DELETE FROM settings;"
        "DELETE FROM permission_records;"
        "DELETE FROM permission_logs;"
        "DELETE FROM contacts;"
        "DELETE FROM messages;"
        "DELETE FROM call_logs;"
        "DELETE FROM playlist_tracks;"
        "DELETE FROM playlists;"
        "DELETE FROM files;"
        "DELETE FROM calendar_events;"
        "DELETE FROM notes;"
        "DELETE FROM alarms;"
        "DELETE FROM bookmarks;"
        "DELETE FROM browser_downloads;"
        "DELETE FROM j2me_apps;"
        "DELETE FROM fm_presets;"
    );
}

} // namespace nokia
