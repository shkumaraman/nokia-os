#ifndef NOKIA_DATABASE_HPP
#define NOKIA_DATABASE_HPP

#include <cstdint>
#include <map>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

struct sqlite3;
struct sqlite3_stmt;

namespace nokia {

struct DbContact {
    int64_t id = 0;
    std::string name;
    std::string phone;
    std::string phone2;
    std::string email;
    std::string groupName = "None";
    std::optional<int32_t> speedDialKey;
    std::string storage = "Phone";
    std::string extraPhonesJson;
};

struct DbMessage {
    int64_t id = 0;
    std::string folder = "INBOX";
    std::string senderOrRecipient;
    std::string subject;
    std::string body;
    int64_t timestamp = 0;
    bool isRead = false;
    std::string type = "SMS";
    std::string attachmentPath;
    std::string attachmentName;
    std::string attachmentMime;
    int32_t attachmentSizeKb = 0;
    std::string deliveryStatus = "Delivered";
    std::string simSlot;
    std::string attachmentsJson;
    std::string recipientStatusesJson;
};

struct DbCallLog {
    int64_t id = 0;
    std::string name;
    std::string number;
    std::string type = "DIALLED"; // MISSED, RECEIVED, DIALLED
    int64_t timestamp = 0;
    int32_t durationSeconds = 0;
};

struct DbFileItem {
    int64_t id = 0;
    std::string name;
    std::string folder = "Images";
    std::string storage = "Phone";
    std::string mimeType = "image/jpeg";
    int32_t sizeKb = 0;
    std::string resourceKey;
    std::string contentText;
    int64_t createdAt = 0;
};

struct DbCalendarEvent {
    int64_t id = 0;
    std::string title;
    std::string note;
    std::string dateIso;
    std::string timeHm = "09:00";
    std::string type = "Reminder";
    bool isDone = false;
};

struct DbNote {
    int64_t id = 0;
    std::string title;
    std::string body;
    int64_t updatedAt = 0;
};

struct DbAlarm {
    int64_t id = 0;
    std::string label = "Alarm";
    std::string timeHm = "07:00";
    bool isEnabled = false;
    bool repeatDaily = true;
    std::string ringtone = "Nokia Tune";
    int32_t repeatDaysMask = 0;
    bool vibrate = true;
};

struct DbBookmark {
    int64_t id = 0;
    std::string title;
    std::string url;
    std::string folder = "Bookmarks";
    int64_t createdAt = 0;
};

struct DbBrowserDownload {
    int64_t id = 0;
    std::string fileName;
    std::string url;
    std::string mimeType = "application/octet-stream";
    int64_t sizeBytes = 0;
    int32_t progressPercent = 0;
    std::string status = "DOWNLOADING";
    std::string localPath;
    int64_t createdAt = 0;
};

struct DbJ2meApp {
    std::string id;
    std::string name;
    std::string vendor;
    std::string version;
    std::string jarName;
    std::string jadMeta;
    int32_t sizeKb = 0;
    std::string description;
    std::string midletClass;
    std::string category = "Games";
    bool isBuiltIn = false;
    bool isInstalled = true;
    std::string rmsJson = "{}";
};

struct DbPermissionRecord {
    std::string appId;
    std::string permission;
    std::string decision = "PROMPT";
    int64_t updatedAt = 0;
};

struct DbPermissionLog {
    int64_t id = 0;
    std::string appId;
    std::string appName;
    std::string permission;
    std::string decision;
    int64_t timestamp = 0;
};

struct DbPlaylist {
    int64_t id = 0;
    std::string name;
    int64_t createdAt = 0;
};

struct DbPlaylistTrack {
    int64_t playlistId = 0;
    int64_t fileId = 0;
    int32_t sortOrder = 0;
    int64_t addedAt = 0;
};

struct DbFmPreset {
    int32_t freqKhz = 98300;
    std::string name;
    std::string streamUrl;
    int64_t updatedAt = 0;
};

/**
 * Pure C++20 embedded SQLite3 database repository (bundled amalgamation).
 * Portable SQLite3 schema with PRAGMA user_version = 1 baseline and transactional migration support.
 */
class NokiaDatabase {
public:
    static constexpr int32_t kSchemaVersion = 1;

    NokiaDatabase() = default;
    ~NokiaDatabase();

    NokiaDatabase(const NokiaDatabase&) = delete;
    NokiaDatabase& operator=(const NokiaDatabase&) = delete;

    bool open(const std::string& dbPath);
    void close();
    [[nodiscard]] bool isOpen() const;
    [[nodiscard]] int32_t schemaVersion() const;
    [[nodiscard]] std::string dbPath() const;
    [[nodiscard]] std::string lastError() const;

    // Contacts
    [[nodiscard]] std::vector<DbContact> listContacts() const;
    int64_t saveContact(const DbContact& contact);
    bool deleteContact(int64_t id);
    bool clearContacts();

    // Messages
    [[nodiscard]] std::vector<DbMessage> listMessages() const;
    int64_t insertMessage(const DbMessage& msg);
    bool updateMessage(const DbMessage& msg);
    bool deleteMessage(int64_t id);
    bool clearMessageFolder(const std::string& folder);
    bool markMessageRead(int64_t id);
    bool clearAllMessages();

    // Call logs
    [[nodiscard]] std::vector<DbCallLog> listCallLogs() const;
    int64_t insertCallLog(const DbCallLog& log);
    bool deleteCallLog(int64_t id);
    bool clearCallLogs(const std::string& typeFilter = "");

    // Files / Gallery
    [[nodiscard]] std::vector<DbFileItem> listFiles() const;
    int64_t insertFile(const DbFileItem& file);
    bool updateFile(const DbFileItem& file);
    bool deleteFile(int64_t id);
    bool clearAllFiles();

    // Calendar & To-do
    [[nodiscard]] std::vector<DbCalendarEvent> listCalendarEvents() const;
    int64_t saveCalendarEvent(const DbCalendarEvent& ev);
    bool deleteCalendarEvent(int64_t id);
    bool clearAllCalendarEvents();

    // Notes
    [[nodiscard]] std::vector<DbNote> listNotes() const;
    int64_t saveNote(const DbNote& note);
    bool deleteNote(int64_t id);
    bool clearAllNotes();

    // Alarms
    [[nodiscard]] std::vector<DbAlarm> listAlarms() const;
    int64_t saveAlarm(const DbAlarm& alarm);
    bool deleteAlarm(int64_t id);
    bool clearAllAlarms();

    // Bookmarks & Browser History
    [[nodiscard]] std::vector<DbBookmark> listBookmarks() const;
    int64_t insertBookmark(const DbBookmark& bm);
    bool deleteBookmark(int64_t id);
    bool clearBookmarksFolder(const std::string& folder);
    bool clearAllBookmarks();

    // Browser Downloads
    [[nodiscard]] std::vector<DbBrowserDownload> listBrowserDownloads() const;
    int64_t insertBrowserDownload(const DbBrowserDownload& dl);
    bool updateBrowserDownload(const DbBrowserDownload& dl);
    bool deleteBrowserDownload(int64_t id);
    bool clearAllBrowserDownloads();

    // J2ME Apps
    [[nodiscard]] std::vector<DbJ2meApp> listJ2meApps() const;
    bool saveJ2meApp(const DbJ2meApp& app);
    bool deleteJ2meApp(const std::string& id);
    bool updateJ2meRms(const std::string& id, const std::string& rmsJson);
    bool clearAllJ2meApps();

    // Permissions
    [[nodiscard]] std::vector<DbPermissionRecord> listPermissionRecords() const;
    bool upsertPermissionRecord(const DbPermissionRecord& rec);
    bool resetPermissionsForApp(const std::string& appId);
    bool resetAllPermissions();

    [[nodiscard]] std::vector<DbPermissionLog> listPermissionLogs() const;
    int64_t insertPermissionLog(const DbPermissionLog& log);
    bool clearPermissionLogs();

    // Settings
    [[nodiscard]] std::map<std::string, std::string> listSettings() const;
    [[nodiscard]] std::string getSetting(const std::string& key, const std::string& defaultValue = "") const;
    bool setSetting(const std::string& key, const std::string& value);
    bool clearSettings();

    // Playlists
    [[nodiscard]] std::vector<DbPlaylist> listPlaylists() const;
    [[nodiscard]] std::vector<DbPlaylistTrack> listPlaylistTracks() const;
    int64_t createPlaylist(const std::string& name, int64_t createdAt);
    bool renamePlaylist(int64_t playlistId, const std::string& newName);
    bool deletePlaylist(int64_t playlistId);
    bool addTrackToPlaylist(int64_t playlistId, int64_t fileId, int32_t sortOrder, int64_t addedAt);
    bool removeTrackFromPlaylist(int64_t playlistId, int64_t fileId);

    // FM Radio Presets
    [[nodiscard]] std::vector<DbFmPreset> listFmPresets() const;
    bool upsertFmPreset(const DbFmPreset& preset);
    bool deleteFmPreset(int32_t freqKhz);
    bool clearFmPresets();

    // Factory Resets
    bool resetFactorySettings();
    bool resetFactoryAll();

private:
    bool execUnlocked(const char* sql);
    bool queryUserVersionUnlocked(int32_t& outVersion) const;
    bool migrateSchemaUnlocked(int32_t fromVersion, int32_t toVersion);
    bool createSchemaUnlocked();
    void setLastErrorUnlocked();

    mutable std::mutex mu_;
    sqlite3* db_ = nullptr;
    std::string dbPath_;
    std::string lastError_;
};

} // namespace nokia

#endif // NOKIA_DATABASE_HPP
