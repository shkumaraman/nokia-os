#include "NokiaOsRuntime.hpp"

#include <algorithm>
#include <cctype>
#include <cstdio>

#include "NokiaOsCore.hpp"
#include "NokiaTelephonyService.hpp"

namespace nokia {

namespace {

std::string toLowerAscii(std::string s) {
    for (char& ch : s) {
        ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    }
    return s;
}

std::vector<DbContact> filteredContacts(const NokiaDatabase& db, const std::string& query) {
    auto all = db.listContacts();
    if (query.empty()) return all;
    const std::string q = toLowerAscii(query);
    std::vector<DbContact> out;
    for (const auto& c : all) {
        if (toLowerAscii(c.name).find(q) != std::string::npos ||
            c.phone.find(query) != std::string::npos ||
            c.phone2.find(query) != std::string::npos) {
            out.push_back(c);
        }
    }
    return out;
}

std::vector<DbMessage> messagesInFolder(const NokiaDatabase& db, const std::string& folder) {
    std::vector<DbMessage> out;
    for (const auto& m : db.listMessages()) {
        if (m.folder == folder) out.push_back(m);
    }
    return out;
}

std::vector<DbCallLog> filteredCallLogs(const NokiaDatabase& db, const std::string& type) {
    std::vector<DbCallLog> out;
    for (const auto& l : db.listCallLogs()) {
        if (type.empty() || l.type == type) out.push_back(l);
    }
    return out;
}

std::string formatDurationHms(int64_t totalSec) {
    const int64_t h = totalSec / 3600;
    const int64_t m = (totalSec % 3600) / 60;
    const int64_t s = totalSec % 60;
    char buf[24]{};
    std::snprintf(buf, sizeof(buf), "%02lld:%02lld:%02lld",
                  static_cast<long long>(h),
                  static_cast<long long>(m),
                  static_cast<long long>(s));
    return std::string(buf);
}

const std::vector<std::string>& messageTemplatesList() {
    static const std::vector<std::string> kTemplates = {
        "Please call me back.",
        "I am in a meeting, will call later.",
        "On my way!",
        "Where are you?",
        "Thank you!",
        "Happy Birthday!"
    };
    return kTemplates;
}

const std::vector<std::string>& contactGroupNames() {
    static const std::vector<std::string> kGroups = {
        "Family",
        "Friends",
        "Work",
        "VIP",
        "None"
    };
    return kGroups;
}

} // namespace

bool NokiaOsRuntime::handleContactsMsgRoute(const std::string& route) {
    if (route == "contacts_list") {
        cm_.contactSearchQuery.clear();
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(core_.db_.listContacts().size()) + 1 : 1;
        core_.uiEngine_.pushScreen("contacts_list", "Contacts", "Options", "View", "Back", cnt, 0);
        return true;
    }
    if (route == "contact_detail") {
        core_.uiEngine_.pushScreen("contact_detail", "Contact", "Options", "Call", "Back", 6, 0);
        return true;
    }
    if (route == "contact_edit") {
        core_.uiEngine_.pushScreen("contact_edit", cm_.editingNewContact ? "Add contact" : "Edit contact", "Save", "Edit", "Back", 6, 0);
        return true;
    }
    if (route == "contact_groups") {
        core_.uiEngine_.pushScreen("contact_groups", "Groups", "Options", "View", "Back", static_cast<int32_t>(contactGroupNames().size()), 0);
        return true;
    }
    if (route == "speed_dial") {
        core_.uiEngine_.pushScreen("speed_dial", "Speed dials", "Assign", "Assign", "Back", 8, 0);
        return true;
    }
    if (route == "business_card") {
        core_.uiEngine_.pushScreen("business_card", "My business card", "Options", "Send", "Back", 3, 0);
        return true;
    }
    if (route == "contact_memory") {
        core_.uiEngine_.pushScreen("contact_memory", "Memory status", "", "", "Back", 4, 0);
        return true;
    }

    // Messaging routes
    if (route == "message_compose" || route == "message_compose_sms") {
        if (route == "message_compose_sms") {
            cm_.editingDraftId = 0;
            cm_.composeType = "SMS";
        } else if (cm_.composeType.empty()) {
            cm_.composeType = "SMS";
        }
        const bool hasExtraRow = (cm_.composeType == "EMAIL" || cm_.composeType == "MMS" || cm_.composeType == "AUDIO");
        const char* title = (cm_.composeType == "EMAIL") ? "Write email" : "Write message";
        core_.uiEngine_.pushScreen("message_compose", title, "Options", "Edit", "Back", hasExtraRow ? 4 : 3, 0);
        return true;
    }
    if (route == "message_compose_mms") {
        cm_.editingDraftId = 0;
        cm_.composeType = "MMS";
        core_.uiEngine_.pushScreen("message_compose", "Multimedia msg", "Options", "Edit", "Back", 4, 0);
        return true;
    }
    if (route == "message_compose_audio") {
        cm_.editingDraftId = 0;
        cm_.composeType = "AUDIO";
        core_.uiEngine_.pushScreen("message_compose", "Audio message", "Options", "Edit", "Back", 4, 0);
        return true;
    }
    if (route == "message_compose_flash") {
        cm_.editingDraftId = 0;
        cm_.composeType = "FLASH";
        core_.uiEngine_.pushScreen("message_compose", "Flash message", "Options", "Edit", "Back", 3, 0);
        return true;
    }
    if (route == "message_send_to") {
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(core_.db_.listContacts().size()) + 1 : 1;
        core_.uiEngine_.pushScreen("message_send_to", "Send to", "Options", "Send", "Back", cnt, 0);
        return true;
    }
    if (route == "message_folder_inbox" || route == "message_folder") {
        if (route == "message_folder_inbox") cm_.activeMsgFolder = "INBOX";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(messagesInFolder(core_.db_, cm_.activeMsgFolder).size()) : 0;
        core_.uiEngine_.pushScreen("message_folder", cm_.activeMsgFolder, "Options", "Read", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "message_folder_sent") {
        cm_.activeMsgFolder = "SENT";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(messagesInFolder(core_.db_, "SENT").size()) : 0;
        core_.uiEngine_.pushScreen("message_folder", "Sent", "Options", "Read", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "message_folder_drafts") {
        cm_.activeMsgFolder = "DRAFTS";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(messagesInFolder(core_.db_, "DRAFTS").size()) : 0;
        core_.uiEngine_.pushScreen("message_folder", "Drafts", "Options", "Open", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "message_folder_outbox") {
        cm_.activeMsgFolder = "OUTBOX";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(messagesInFolder(core_.db_, "OUTBOX").size()) : 0;
        core_.uiEngine_.pushScreen("message_folder", "Outbox", "Options", "Read", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "message_folder_saved") {
        cm_.activeMsgFolder = "SAVED";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(messagesInFolder(core_.db_, "SAVED").size()) : 0;
        core_.uiEngine_.pushScreen("message_folder", "Saved", "Options", "Read", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "message_read") {
        core_.uiEngine_.pushScreen("message_read", "Message", "Options", "Reply", "Back", 0, 0);
        return true;
    }
    if (route == "message_templates") {
        core_.uiEngine_.pushScreen("message_templates", "Templates", "Options", "Use", "Back", static_cast<int32_t>(messageTemplatesList().size()), 0);
        return true;
    }
    if (route == "message_settings") {
        core_.uiEngine_.pushScreen("message_settings", "Msg settings", "Options", "Change", "Back", 4, 0);
        return true;
    }
    if (route == "service_commands") {
        core_.uiEngine_.pushScreen("service_commands", "Service commands", "Options", "Send", "Back", 4, 0);
        return true;
    }
    if (route == "instant_messaging") {
        core_.uiEngine_.pushScreen("instant_messaging", "Chat", "Options", "Send", "Back", 3, 0);
        return true;
    }
    if (route == "voice_mailbox") {
        core_.uiEngine_.pushScreen("voice_mailbox", "Voice mail", "Options", "Call", "Back", 2, 0);
        return true;
    }
    if (route == "mail_home") {
        core_.uiEngine_.pushScreen("mail_home", "Email", "Options", "Open", "Back", 5, 0);
        return true;
    }
    if (route == "email_settings") {
        core_.uiEngine_.pushScreen("email_settings", "SMTP Settings", "Options", "Edit", "Back", 8, 0);
        return true;
    }

    // Call Register routes
    if (route == "call_log_missed") {
        cm_.callLogFilter = "MISSED";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(filteredCallLogs(core_.db_, "MISSED").size()) : 0;
        core_.uiEngine_.pushScreen("call_log_list", "Missed calls", "Options", "Call", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "call_log_received") {
        cm_.callLogFilter = "RECEIVED";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(filteredCallLogs(core_.db_, "RECEIVED").size()) : 0;
        core_.uiEngine_.pushScreen("call_log_list", "Received calls", "Options", "Call", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "call_log_dialled") {
        cm_.callLogFilter = "DIALLED";
        const int32_t cnt = core_.db_.isOpen() ? static_cast<int32_t>(filteredCallLogs(core_.db_, "DIALLED").size()) : 0;
        core_.uiEngine_.pushScreen("call_log_list", "Dialled numbers", "Options", "Call", "Back", std::max<int32_t>(1, cnt), 0);
        return true;
    }
    if (route == "call_timers") {
        core_.uiEngine_.pushScreen("call_timers", "Call timers", "Reset", "Reset", "Back", 4, 0);
        return true;
    }
    if (route == "data_counters") {
        core_.uiEngine_.pushScreen("data_counters", "Data counter", "Reset", "Reset", "Back", 4, 0);
        return true;
    }
    if (route == "message_log") {
        core_.uiEngine_.pushScreen("message_log", "Message log", "Clear", "", "Back", 3, 0);
        return true;
    }
    if (route == "positioning_log") {
        core_.uiEngine_.pushScreen("positioning_log", "Positioning log", "", "", "Back", 2, 0);
        return true;
    }

    return false;
}

bool NokiaOsRuntime::openContactsMsgOptions(NokiaUiScreenId sid) {
    switch (sid) {
        case NokiaUiScreenId::CONTACTS_LIST: {
            const auto list = filteredContacts(core_.db_, cm_.contactSearchQuery);
            const int32_t sel = core_.uiEngine_.currentSelectedIndex();
            const bool hasSelectedContact = (sel > 0 && sel - 1 < static_cast<int32_t>(list.size()));
            std::vector<std::string> opts = {"Add new contact", "Search"};
            if (hasSelectedContact) {
                opts.push_back("Call");
                opts.push_back("Send SMS");
                opts.push_back("Edit");
                opts.push_back("Delete");
                opts.push_back("Share vCard");
            }
            openContextOptions(std::move(opts), [this, list, sel, hasSelectedContact](int32_t idx) {
                if (idx == 0) {
                    cm_.editingContact = DbContact{};
                    cm_.editingNewContact = true;
                    navigateToRoute("contact_edit");
                } else if (idx == 1) {
                    openTextInput(TextInputConfig{"Search contacts", cm_.contactSearchQuery, "Name or number", NokiaInputService::kTypeText, 40, false, false, ""}, [this](const std::string& q) {
                        cm_.contactSearchQuery = q;
                        const auto f = filteredContacts(core_.db_, cm_.contactSearchQuery);
                        core_.uiEngine_.setItemCount(static_cast<int32_t>(f.size()) + 1);
                        core_.uiEngine_.setSelectedIndex(0);
                    });
                } else if (hasSelectedContact) {
                    const auto& c = list[static_cast<size_t>(sel - 1)];
                    if (idx == 2) {
                        startCall(c.phone, lastTickMs_);
                    } else if (idx == 3) {
                        cm_.editingDraftId = 0;
                        cm_.composeTo = c.phone;
                        cm_.composeType = "SMS";
                        navigateToRoute("message_compose");
                    } else if (idx == 4) {
                        cm_.editingContact = c;
                        cm_.editingNewContact = false;
                        navigateToRoute("contact_edit");
                    } else if (idx == 5) {
                        const int64_t cid = c.id;
                        openConfirmDialog("Delete contact", "Delete " + c.name + "?", [this, cid]() {
                            core_.db_.deleteContact(cid);
                            const auto f = filteredContacts(core_.db_, cm_.contactSearchQuery);
                            core_.uiEngine_.setItemCount(static_cast<int32_t>(f.size()) + 1);
                            showToast("Deleted");
                        });
                    } else if (idx == 6) {
                        const std::string vcard = NokiaOsCore::telBuildVCard21(c.name, c.phone, c.phone2, c.email);
                        const auto* shareOps = nokia_platform_share_ops();
                        if (shareOps && shareOps->share_text) {
                            shareOps->share_text(shareOps->user_data, c.name.c_str(), vcard.c_str());
                            showToast("Shared vCard");
                        } else {
                            showToast("vCard ready");
                        }
                    }
                }
            });
            return true;
        }

        case NokiaUiScreenId::CONTACT_DETAIL: {
            openContextOptions({"Call", "Send SMS", "Send Email", "Edit contact", "Share vCard", "Delete contact"}, [this](int32_t idx) {
                DbContact found;
                for (const auto& c : core_.db_.listContacts()) {
                    if (c.id == cm_.selectedContactId) { found = c; break; }
                }
                if (found.id == 0) return;
                if (idx == 0) startCall(found.phone, lastTickMs_);
                else if (idx == 1) { cm_.editingDraftId = 0; cm_.composeTo = found.phone; cm_.composeType = "SMS"; navigateToRoute("message_compose"); }
                else if (idx == 2) { cm_.editingDraftId = 0; cm_.composeTo = found.email; cm_.composeType = "EMAIL"; navigateToRoute("message_compose"); }
                else if (idx == 3) { cm_.editingContact = found; cm_.editingNewContact = false; navigateToRoute("contact_edit"); }
                else if (idx == 4) {
                    const std::string vcard = NokiaOsCore::telBuildVCard21(found.name, found.phone, found.phone2, found.email);
                    const auto* shareOps = nokia_platform_share_ops();
                    if (shareOps && shareOps->share_text) {
                        shareOps->share_text(shareOps->user_data, found.name.c_str(), vcard.c_str());
                    }
                    showToast("vCard shared");
                } else if (idx == 5) {
                    const int64_t cid = found.id;
                    openConfirmDialog("Delete contact", "Delete " + found.name + "?", [this, cid]() {
                        core_.db_.deleteContact(cid);
                        popBackAndSync();
                        showToast("Deleted");
                    });
                }
            });
            return true;
        }

        case NokiaUiScreenId::MESSAGE_COMPOSE: {
            std::vector<std::string> opts = {"Send to...", "Attach file", "Insert template", "Save to Drafts", "Clear draft"};
            openContextOptions(std::move(opts), [this](int32_t idx) {
                if (idx == 0) {
                    if (cm_.composeBody.empty() && cm_.composeAttName.empty()) {
                        showToast("Write message first");
                        return;
                    }
                    navigateToRoute("message_send_to");
                } else if (idx == 1) {
                    pendingPickTarget_ = PendingPickTarget::MESSAGE_ATTACHMENT;
                    if (core_.hal_.host.request_action != nullptr) {
                        core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, "*/*", "attachment");
                    } else {
                        showToast("File picker unavailable");
                    }
                } else if (idx == 2) {
                    navigateToRoute("message_templates");
                } else if (idx == 3) {
                    if (cm_.editingDraftId > 0) {
                        core_.db_.deleteMessage(cm_.editingDraftId);
                    }
                    DbMessage draft;
                    draft.folder = "DRAFTS";
                    draft.senderOrRecipient = cm_.composeTo;
                    draft.subject = cm_.composeSubject;
                    draft.body = cm_.composeBody;
                    draft.type = cm_.composeType;
                    draft.isRead = true;
                    draft.timestamp = static_cast<int64_t>(core_.halMonotonicMs());
                    draft.attachmentPath = cm_.composeAttPath;
                    draft.attachmentName = cm_.composeAttName;
                    draft.attachmentMime = cm_.composeAttMime;
                    draft.attachmentSizeKb = cm_.composeAttSizeKb;
                    cm_.editingDraftId = core_.db_.insertMessage(draft);
                    showToast("Saved to Drafts");
                } else if (idx == 4) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo.clear();
                    cm_.composeSubject.clear();
                    cm_.composeBody.clear();
                    cm_.composeAttPath.clear();
                    cm_.composeAttName.clear();
                    cm_.composeAttMime.clear();
                    cm_.composeAttSizeKb = 0;
                    showToast("Cleared");
                }
            });
            return true;
        }

        case NokiaUiScreenId::MESSAGE_FOLDER: {
            const auto msgs = messagesInFolder(core_.db_, cm_.activeMsgFolder);
            const int32_t sel = core_.uiEngine_.currentSelectedIndex();
            openContextOptions({"Open", "New message", "Delete", "Delete all"}, [this, msgs, sel](int32_t idx) {
                if (idx == 0 && sel >= 0 && sel < static_cast<int32_t>(msgs.size())) {
                    handleContactsMsgKey(NokiaUiScreenId::MESSAGE_FOLDER, NOKIA_KEY_SELECT, false, lastTickMs_);
                } else if (idx == 1) {
                    navigateToRoute("message_compose_sms");
                } else if (idx == 2 && sel >= 0 && sel < static_cast<int32_t>(msgs.size())) {
                    core_.db_.deleteMessage(msgs[static_cast<size_t>(sel)].id);
                    const auto rem = messagesInFolder(core_.db_, cm_.activeMsgFolder);
                    core_.uiEngine_.setItemCount(std::max<int32_t>(1, static_cast<int32_t>(rem.size())));
                    showToast("Deleted");
                } else if (idx == 3) {
                    openConfirmDialog("Clear folder", "Delete all messages in " + cm_.activeMsgFolder + "?", [this]() {
                        core_.db_.clearMessageFolder(cm_.activeMsgFolder);
                        core_.uiEngine_.setItemCount(1);
                        core_.uiEngine_.setSelectedIndex(0);
                        showToast("Folder cleared");
                    });
                }
            });
            return true;
        }

        case NokiaUiScreenId::MESSAGE_READ: {
            openContextOptions({"Reply", "Forward", "Call sender", "Save message", "Delete"}, [this](int32_t idx) {
                DbMessage msg;
                for (const auto& m : core_.db_.listMessages()) {
                    if (m.id == cm_.selectedMsgId) { msg = m; break; }
                }
                if (msg.id == 0) return;
                if (idx == 0) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo = msg.senderOrRecipient;
                    cm_.composeSubject = msg.subject.empty() ? "" : ("Re: " + msg.subject);
                    cm_.composeBody.clear();
                    cm_.composeType = (msg.type == "EMAIL") ? "EMAIL" : "SMS";
                    navigateToRoute("message_compose");
                } else if (idx == 1) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo.clear();
                    cm_.composeSubject = msg.subject;
                    cm_.composeBody = msg.body;
                    cm_.composeType = (msg.type == "EMAIL") ? "EMAIL" : "SMS";
                    navigateToRoute("message_compose");
                } else if (idx == 2) {
                    if (!msg.senderOrRecipient.empty()) startCall(msg.senderOrRecipient, lastTickMs_);
                } else if (idx == 3) {
                    DbMessage saved = msg;
                    saved.id = 0;
                    saved.folder = "SAVED";
                    core_.db_.insertMessage(saved);
                    showToast("Saved");
                } else if (idx == 4) {
                    core_.db_.deleteMessage(msg.id);
                    popBackAndSync();
                    showToast("Deleted");
                }
            });
            return true;
        }

        case NokiaUiScreenId::MAIL_HOME: {
            openContextOptions({"Compose Email", "Sync Inbox (IMAP)", "Email Settings", "Sent Emails"}, [this](int32_t idx) {
                if (idx == 0) {
                    cm_.editingDraftId = 0;
                    cm_.composeType = "EMAIL";
                    navigateToRoute("message_compose");
                } else if (idx == 1) {
                    std::string imapHost = core_.db_.getSetting("imap_host", "");
                    if (imapHost.empty() && cm_.smtpConfig.smtpHost.rfind("smtp.", 0) == 0) {
                        imapHost = "imap." + cm_.smtpConfig.smtpHost.substr(5);
                    }
                    const std::string user = cm_.smtpConfig.username.empty() ? cm_.smtpConfig.senderEmail : cm_.smtpConfig.username;
                    if (imapHost.empty() || user.empty() || cm_.smtpConfig.password.empty()) {
                        showToast("Configure IMAP/SMTP first");
                        return;
                    }
                    char outJson[32768]{};
                    if (core_.hal_.mail.sync_imap != nullptr) {
                        if (!core_.hal_.mail.sync_imap(core_.hal_.user_ctx, imapHost.c_str(), 993, user.c_str(), cm_.smtpConfig.password.c_str(), 10, outJson, sizeof(outJson))) {
                            showToast("IMAP sync failed");
                            return;
                        }
                        std::string payload(outJson);
                        int32_t imported = 0;
                        size_t pos = 0;
                        while (imported < 20) {
                            const size_t objStart = payload.find('{', pos);
                            if (objStart == std::string::npos) break;
                            const size_t objEnd = payload.find('}', objStart + 1);
                            if (objEnd == std::string::npos) break;
                            const std::string obj = payload.substr(objStart, objEnd - objStart + 1);
                            DbMessage m;
                            m.folder = "INBOX";
                            m.type = "EMAIL";
                            const size_t sKey = obj.find("\"subject\":\"");
                            if (sKey != std::string::npos) {
                                const size_t sEnd = obj.find('"', sKey + 11);
                                if (sEnd != std::string::npos) m.subject = obj.substr(sKey + 11, sEnd - (sKey + 11));
                            }
                            const size_t fKey = obj.find("\"from\":\"");
                            if (fKey != std::string::npos) {
                                const size_t fEnd = obj.find('"', fKey + 8);
                                if (fEnd != std::string::npos) m.senderOrRecipient = obj.substr(fKey + 8, fEnd - (fKey + 8));
                            }
                            if (!m.subject.empty() || !m.senderOrRecipient.empty()) {
                                if (m.senderOrRecipient.empty()) m.senderOrRecipient = imapHost;
                                m.body = m.subject;
                                m.isRead = false;
                                m.timestamp = static_cast<int64_t>(core_.halMonotonicMs());
                                core_.db_.insertMessage(m);
                                ++imported;
                            }
                            pos = objEnd + 1;
                        }
                        showToast(imported > 0 ? ("Synced " + std::to_string(imported) + " emails") : "Inbox up to date");
                    } else if (core_.hal_.host.request_action != nullptr) {
                        const std::string meta = user + "|" + cm_.smtpConfig.password;
                        core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SYNC_IMAP, imapHost.c_str(), meta.c_str());
                        showToast("Syncing inbox...");
                    } else {
                        showToast("IMAP sync unavailable");
                    }
                } else if (idx == 2) {
                    navigateToRoute("email_settings");
                } else if (idx == 3) {
                    navigateToRoute("message_folder_sent");
                }
            });
            return true;
        }

        case NokiaUiScreenId::CALL_LOG_LIST: {
            const auto logs = filteredCallLogs(core_.db_, cm_.callLogFilter);
            const int32_t sel = core_.uiEngine_.currentSelectedIndex();
            openContextOptions({"Call", "Send SMS", "Delete", "Clear list"}, [this, logs, sel](int32_t idx) {
                if (idx == 0 && sel >= 0 && sel < static_cast<int32_t>(logs.size())) {
                    startCall(logs[static_cast<size_t>(sel)].number, lastTickMs_);
                } else if (idx == 1 && sel >= 0 && sel < static_cast<int32_t>(logs.size())) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo = logs[static_cast<size_t>(sel)].number;
                    cm_.composeType = "SMS";
                    navigateToRoute("message_compose");
                } else if (idx == 2 && sel >= 0 && sel < static_cast<int32_t>(logs.size())) {
                    core_.db_.deleteCallLog(logs[static_cast<size_t>(sel)].id);
                    const auto rem = filteredCallLogs(core_.db_, cm_.callLogFilter);
                    core_.uiEngine_.setItemCount(std::max<int32_t>(1, static_cast<int32_t>(rem.size())));
                    showToast("Deleted");
                } else if (idx == 3) {
                    core_.db_.clearCallLogs(cm_.callLogFilter);
                    core_.uiEngine_.setItemCount(1);
                    showToast("Cleared");
                }
            });
            return true;
        }

        default:
            return false;
    }
}

bool NokiaOsRuntime::handleContactsMsgKey(NokiaUiScreenId sid, NokiaKeyCode code, bool /*isLongPress*/, uint64_t nowMs) {
    switch (sid) {
        case NokiaUiScreenId::CONTACTS_LIST: {
            const auto list = filteredContacts(core_.db_, cm_.contactSearchQuery);
            const int32_t count = static_cast<int32_t>(list.size()) + 1;
            core_.uiEngine_.setItemCount(count);
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if (code == NOKIA_KEY_CALL) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel > 0 && sel - 1 < static_cast<int32_t>(list.size())) {
                    startCall(list[static_cast<size_t>(sel - 1)].phone, nowMs);
                }
                return true;
            }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    cm_.editingContact = DbContact{};
                    cm_.editingNewContact = true;
                    navigateToRoute("contact_edit");
                } else if (sel - 1 < static_cast<int32_t>(list.size())) {
                    cm_.selectedContactId = list[static_cast<size_t>(sel - 1)].id;
                    navigateToRoute("contact_detail");
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CONTACT_DETAIL: {
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 6); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 6); return true; }
            DbContact found;
            for (const auto& c : core_.db_.listContacts()) {
                if (c.id == cm_.selectedContactId) { found = c; break; }
            }
            if (code == NOKIA_KEY_CALL || code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (code == NOKIA_KEY_CALL || sel == 0) {
                    if (!found.phone.empty()) startCall(found.phone, nowMs);
                } else if (sel == 1 && !found.phone2.empty()) {
                    startCall(found.phone2, nowMs);
                } else if (sel == 2) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo = found.phone;
                    cm_.composeType = "SMS";
                    navigateToRoute("message_compose");
                } else if (sel == 3) {
                    cm_.editingDraftId = 0;
                    cm_.composeTo = found.email;
                    cm_.composeType = "EMAIL";
                    navigateToRoute("message_compose");
                } else if (sel == 4 || sel == 5) {
                    cm_.editingContact = found;
                    cm_.editingNewContact = false;
                    navigateToRoute("contact_edit");
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CONTACT_EDIT: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 6); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 6); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) {
                if (cm_.editingContact.name.empty() && cm_.editingContact.phone.empty()) {
                    showToast("Enter name or number", nowMs);
                    return true;
                }
                if (cm_.editingContact.name.empty()) cm_.editingContact.name = cm_.editingContact.phone;
                core_.db_.saveContact(cm_.editingContact);
                popBackAndSync();
                showToast("Contact saved", nowMs);
                return true;
            }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    openTextInput(TextInputConfig{"Name", cm_.editingContact.name, "Contact name", NokiaInputService::kTypeText, 48, false, false, ""}, [this](const std::string& v) {
                        cm_.editingContact.name = v;
                    });
                } else if (sel == 1) {
                    openTextInput(TextInputConfig{"Mobile", cm_.editingContact.phone, "Phone number", NokiaInputService::kTypePhone, 28, false, false, ""}, [this](const std::string& v) {
                        cm_.editingContact.phone = v;
                    });
                } else if (sel == 2) {
                    openTextInput(TextInputConfig{"Other phone", cm_.editingContact.phone2, "Secondary number", NokiaInputService::kTypePhone, 28, false, false, ""}, [this](const std::string& v) {
                        cm_.editingContact.phone2 = v;
                    });
                } else if (sel == 3) {
                    openTextInput(TextInputConfig{"Email", cm_.editingContact.email, "user@example.com", NokiaInputService::kTypeEmail, 80, false, false, ""}, [this](const std::string& v) {
                        cm_.editingContact.email = v;
                    });
                } else if (sel == 4) {
                    const auto& g = contactGroupNames();
                    size_t idx = 0;
                    for (size_t i = 0; i < g.size(); ++i) {
                        if (g[i] == cm_.editingContact.groupName) { idx = (i + 1) % g.size(); break; }
                    }
                    cm_.editingContact.groupName = g[idx];
                } else if (sel == 5) {
                    cm_.editingContact.storage = (cm_.editingContact.storage == "SIM") ? "Phone" : "SIM";
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CONTACT_GROUPS: {
            const int32_t count = static_cast<int32_t>(contactGroupNames().size());
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                cm_.selectedGroup = contactGroupNames()[static_cast<size_t>(core_.uiEngine_.currentSelectedIndex())];
                showToast("Group: " + cm_.selectedGroup, nowMs);
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::SPEED_DIAL: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 8); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 8); return true; }
            const int32_t keyNum = core_.uiEngine_.currentSelectedIndex() + 2;
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const auto contacts = core_.db_.listContacts();
                if (contacts.empty()) {
                    showToast("No contacts available", nowMs);
                    return true;
                }
                std::vector<std::string> opts;
                opts.push_back("Clear key " + std::to_string(keyNum));
                const size_t limit = std::min<size_t>(contacts.size(), 24u);
                for (size_t i = 0; i < limit; ++i) {
                    const auto& c = contacts[i];
                    opts.push_back(c.name.empty() ? c.phone : c.name);
                }
                openContextOptions(opts, [this, contacts, keyNum, limit](int32_t opt) {
                    for (auto c : contacts) {
                        if (c.speedDialKey.has_value() && *c.speedDialKey == keyNum) {
                            c.speedDialKey.reset();
                            core_.db_.saveContact(c);
                        }
                    }
                    if (opt == 0) {
                        showToast("Key " + std::to_string(keyNum) + " cleared");
                        return;
                    }
                    const size_t pick = static_cast<size_t>(opt - 1);
                    if (pick < limit) {
                        DbContact chosen = contacts[pick];
                        chosen.speedDialKey = keyNum;
                        core_.db_.saveContact(chosen);
                        showToast("Key " + std::to_string(keyNum) + ": " + (chosen.name.empty() ? chosen.phone : chosen.name));
                    }
                });
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::BUSINESS_CARD: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 3); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 3); return true; }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                const std::string curName = core_.db_.getSetting("owner_name", "Nokia User");
                const std::string curPhone = core_.db_.getSetting("owner_phone", "+919820001122");
                const std::string curEmail = core_.db_.getSetting("owner_email", "user@nokia.local");
                if (sel == 0) {
                    openTextInput(TextInputConfig{"My Name", curName, "Your name", NokiaInputService::kTypeText, 48, false, false, ""}, [this](const std::string& v) {
                        core_.db_.setSetting("owner_name", v);
                    });
                } else if (sel == 1) {
                    openTextInput(TextInputConfig{"My Number", curPhone, "Phone", NokiaInputService::kTypePhone, 28, false, false, ""}, [this](const std::string& v) {
                        core_.db_.setSetting("owner_phone", v);
                    });
                } else if (sel == 2) {
                    openTextInput(TextInputConfig{"My Email", curEmail, "Email", NokiaInputService::kTypeEmail, 64, false, false, ""}, [this](const std::string& v) {
                        core_.db_.setSetting("owner_email", v);
                    });
                }
                return true;
            }
            if (code == NOKIA_KEY_SOFT_LEFT) {
                const std::string vcard = NokiaOsCore::telBuildVCard21(
                    core_.db_.getSetting("owner_name", "Nokia User"),
                    core_.db_.getSetting("owner_phone", "+919820001122"),
                    "",
                    core_.db_.getSetting("owner_email", "user@nokia.local")
                );
                const auto* shareOps = nokia_platform_share_ops();
                if (shareOps && shareOps->share_text) {
                    shareOps->share_text(shareOps->user_data, "Business Card", vcard.c_str());
                }
                showToast("Sent Business Card", nowMs);
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CONTACT_MEMORY:
        case NokiaUiScreenId::POSITIONING_LOG:
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            return true;

        case NokiaUiScreenId::MESSAGE_COMPOSE: {
            const int32_t rowCount = (cm_.composeType == "EMAIL" || cm_.composeType == "MMS" || cm_.composeType == "AUDIO") ? 4 : 3;
            core_.uiEngine_.setItemCount(rowCount);
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, rowCount); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, rowCount); return true; }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    const int32_t itype = (cm_.composeType == "EMAIL") ? NokiaInputService::kTypeEmail : NokiaInputService::kTypePhone;
                    openTextInput(TextInputConfig{"Recipient", cm_.composeTo, "Number or email", itype, 64, false, false, ""}, [this](const std::string& v) {
                        cm_.composeTo = v;
                    });
                } else if (sel == 1) {
                    openTextInput(TextInputConfig{"Message text", cm_.composeBody, "Write message", NokiaInputService::kTypeText, 640, true, false, ""}, [this](const std::string& v) {
                        cm_.composeBody = v;
                    });
                } else if (sel == 2 && cm_.composeType == "EMAIL") {
                    openTextInput(TextInputConfig{"Subject", cm_.composeSubject, "Subject", NokiaInputService::kTypeText, 120, false, false, ""}, [this](const std::string& v) {
                        cm_.composeSubject = v;
                    });
                } else if (sel == 2 && (cm_.composeType == "MMS" || cm_.composeType == "AUDIO")) {
                    pendingPickTarget_ = PendingPickTarget::MESSAGE_ATTACHMENT;
                    const char* mimeFilter = (cm_.composeType == "AUDIO") ? "audio/*" : "*/*";
                    if (core_.hal_.host.request_action != nullptr) {
                        core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, mimeFilter, "attachment");
                    } else {
                        showToast("File picker unavailable", nowMs);
                    }
                } else {
                    if (cm_.composeTo.empty()) {
                        navigateToRoute("message_send_to");
                    } else {
                        DbMessage m;
                        m.folder = "SENT";
                        m.senderOrRecipient = cm_.composeTo;
                        m.subject = cm_.composeSubject;
                        m.body = cm_.composeBody;
                        m.type = cm_.composeType;
                        m.isRead = true;
                        m.timestamp = static_cast<int64_t>(core_.halMonotonicMs());
                        m.attachmentPath = cm_.composeAttPath;
                        m.attachmentName = cm_.composeAttName;
                        m.attachmentMime = cm_.composeAttMime;
                        m.attachmentSizeKb = cm_.composeAttSizeKb;
                        bool sendOk = true;
                        std::string errMsg;
                        if (cm_.composeType == "EMAIL") {
                            if (core_.isMailSmtpConfigured()) {
                                const std::string rfc = core_.mailBuildRfc5322(
                                    cm_.smtpConfig.senderEmail, cm_.smtpConfig.senderName,
                                    cm_.composeTo, cm_.composeSubject, cm_.composeBody, formatRfc5322Now()
                                );
                                if (core_.hal_.mail.send_smtp != nullptr) {
                                    sendOk = core_.hal_.mail.send_smtp(
                                        core_.hal_.user_ctx,
                                        cm_.smtpConfig.smtpHost.c_str(),
                                        cm_.smtpConfig.smtpPort,
                                        static_cast<int32_t>(cm_.smtpConfig.security),
                                        cm_.smtpConfig.username.c_str(),
                                        cm_.smtpConfig.password.c_str(),
                                        cm_.smtpConfig.senderEmail.c_str(),
                                        cm_.composeTo.c_str(),
                                        rfc.c_str()
                                    );
                                    if (!sendOk) errMsg = "SMTP send failed";
                                } else if (core_.hal_.host.request_action != nullptr) {
                                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SEND_SMTP_MAIL, cm_.composeTo.c_str(), rfc.c_str());
                                } else {
                                    sendOk = false;
                                    errMsg = "SMTP unavailable";
                                }
                            } else {
                                sendOk = false;
                                errMsg = "Configure SMTP first";
                            }
                        } else if (cm_.composeType == "MMS") {
                            if (core_.hal_.telephony.send_mms != nullptr) {
                                sendOk = core_.hal_.telephony.send_mms(core_.hal_.user_ctx, 0, cm_.composeTo.c_str(), cm_.composeBody.c_str(), cm_.composeAttPath.c_str(), cm_.composeAttMime.c_str());
                                if (!sendOk) errMsg = "MMS failed (check MMSC)";
                            } else if (core_.hal_.host.request_action != nullptr) {
                                const std::string payload = cm_.composeAttPath + "|" + cm_.composeAttMime + "|" + cm_.composeBody;
                                core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SEND_MMS, cm_.composeTo.c_str(), payload.c_str());
                            } else {
                                sendOk = false;
                                errMsg = "MMS unavailable";
                            }
                        } else if (core_.hal_.telephony.send_sms != nullptr) {
                            sendOk = core_.hal_.telephony.send_sms(core_.hal_.user_ctx, resolvedSmsSimSlot(), cm_.composeTo.c_str(), cm_.composeBody.c_str());
                            if (!sendOk) errMsg = "SMS send failed";
                        }
                        if (!sendOk) {
                            showToast(errMsg.empty() ? "Send failed" : errMsg, nowMs);
                            return true;
                        }
                        if (cm_.editingDraftId > 0) {
                            core_.db_.deleteMessage(cm_.editingDraftId);
                            cm_.editingDraftId = 0;
                        }
                        core_.db_.insertMessage(m);
                        cm_.composeBody.clear();
                        cm_.composeSubject.clear();
                        cm_.composeAttName.clear();
                        cm_.composeAttPath.clear();
                        cm_.composeAttMime.clear();
                        cm_.composeAttSizeKb = 0;
                        popBackAndSync();
                        showToast("Message sent", nowMs);
                    }
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_SEND_TO: {
            const auto contacts = core_.db_.listContacts();
            const int32_t count = static_cast<int32_t>(contacts.size()) + 1;
            core_.uiEngine_.setItemCount(count);
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    const int32_t itype = (cm_.composeType == "EMAIL") ? NokiaInputService::kTypeEmail : NokiaInputService::kTypePhone;
                    openTextInput(TextInputConfig{"Enter recipient", cm_.composeTo, "Number or email", itype, 64, false, false, ""}, [this](const std::string& v) {
                        cm_.composeTo = v;
                        popBackAndSync();
                    });
                } else if (sel - 1 < static_cast<int32_t>(contacts.size())) {
                    const auto& c = contacts[static_cast<size_t>(sel - 1)];
                    const std::string dest = (cm_.composeType == "EMAIL" && !c.email.empty()) ? c.email : c.phone;
                    if (dest.empty()) {
                        showToast("No address or number", nowMs);
                        return true;
                    }
                    DbMessage m;
                    m.folder = "SENT";
                    m.senderOrRecipient = dest;
                    m.subject = cm_.composeSubject;
                    m.body = cm_.composeBody;
                    m.type = cm_.composeType;
                    m.isRead = true;
                    m.timestamp = static_cast<int64_t>(core_.halMonotonicMs());
                    m.attachmentPath = cm_.composeAttPath;
                    m.attachmentName = cm_.composeAttName;
                    m.attachmentMime = cm_.composeAttMime;
                    m.attachmentSizeKb = cm_.composeAttSizeKb;
                    bool sendOk = true;
                    std::string errMsg;
                    if (cm_.composeType == "EMAIL") {
                        if (core_.isMailSmtpConfigured()) {
                            const std::string rfc = core_.mailBuildRfc5322(
                                cm_.smtpConfig.senderEmail, cm_.smtpConfig.senderName,
                                dest, cm_.composeSubject, cm_.composeBody, formatRfc5322Now()
                            );
                            if (core_.hal_.mail.send_smtp != nullptr) {
                                sendOk = core_.hal_.mail.send_smtp(
                                    core_.hal_.user_ctx,
                                    cm_.smtpConfig.smtpHost.c_str(),
                                    cm_.smtpConfig.smtpPort,
                                    static_cast<int32_t>(cm_.smtpConfig.security),
                                    cm_.smtpConfig.username.c_str(),
                                    cm_.smtpConfig.password.c_str(),
                                    cm_.smtpConfig.senderEmail.c_str(),
                                    dest.c_str(),
                                    rfc.c_str()
                                );
                                if (!sendOk) errMsg = "SMTP send failed";
                            } else if (core_.hal_.host.request_action != nullptr) {
                                core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SEND_SMTP_MAIL, dest.c_str(), rfc.c_str());
                            } else {
                                sendOk = false;
                                errMsg = "SMTP unavailable";
                            }
                        } else {
                            sendOk = false;
                            errMsg = "Configure SMTP first";
                        }
                    } else if (cm_.composeType == "MMS") {
                        if (core_.hal_.telephony.send_mms != nullptr) {
                            sendOk = core_.hal_.telephony.send_mms(core_.hal_.user_ctx, 0, dest.c_str(), cm_.composeBody.c_str(), cm_.composeAttPath.c_str(), cm_.composeAttMime.c_str());
                            if (!sendOk) errMsg = "MMS failed (check MMSC)";
                        } else if (core_.hal_.host.request_action != nullptr) {
                            const std::string payload = cm_.composeAttPath + "|" + cm_.composeAttMime + "|" + cm_.composeBody;
                            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SEND_MMS, dest.c_str(), payload.c_str());
                        } else {
                            sendOk = false;
                            errMsg = "MMS unavailable";
                        }
                    } else if (core_.hal_.telephony.send_sms != nullptr) {
                        sendOk = core_.hal_.telephony.send_sms(core_.hal_.user_ctx, resolvedSmsSimSlot(), dest.c_str(), cm_.composeBody.c_str());
                        if (!sendOk) errMsg = "SMS send failed";
                    }
                    if (!sendOk) {
                        showToast(errMsg.empty() ? "Send failed" : errMsg, nowMs);
                        return true;
                    }
                    if (cm_.editingDraftId > 0) {
                        core_.db_.deleteMessage(cm_.editingDraftId);
                        cm_.editingDraftId = 0;
                    }
                    core_.db_.insertMessage(m);
                    cm_.composeBody.clear();
                    cm_.composeSubject.clear();
                    cm_.composeAttName.clear();
                    cm_.composeAttPath.clear();
                    cm_.composeAttMime.clear();
                    cm_.composeAttSizeKb = 0;
                    popToStandbyAndSync();
                    showToast("Sent to " + (c.name.empty() ? dest : c.name), nowMs);
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_FOLDER: {
            const auto msgs = messagesInFolder(core_.db_, cm_.activeMsgFolder);
            const int32_t count = std::max<int32_t>(1, static_cast<int32_t>(msgs.size()));
            core_.uiEngine_.setItemCount(count);
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if (code == NOKIA_KEY_SELECT && !msgs.empty()) {
                const int32_t sel = std::clamp<int32_t>(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(msgs.size()) - 1);
                const auto& m = msgs[static_cast<size_t>(sel)];
                if (cm_.activeMsgFolder == "DRAFTS") {
                    cm_.editingDraftId = m.id;
                    cm_.composeTo = m.senderOrRecipient;
                    cm_.composeSubject = m.subject;
                    cm_.composeBody = m.body;
                    cm_.composeType = m.type;
                    cm_.composeAttPath = m.attachmentPath;
                    cm_.composeAttName = m.attachmentName;
                    cm_.composeAttMime = m.attachmentMime;
                    cm_.composeAttSizeKb = m.attachmentSizeKb;
                    navigateToRoute("message_compose");
                } else {
                    cm_.selectedMsgId = m.id;
                    core_.db_.markMessageRead(m.id);
                    navigateToRoute("message_read");
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_READ: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_SELECT) {
                for (const auto& m : core_.db_.listMessages()) {
                    if (m.id == cm_.selectedMsgId) {
                        cm_.editingDraftId = 0;
                        cm_.composeTo = m.senderOrRecipient;
                        cm_.composeSubject = m.subject.empty() ? "" : ("Re: " + m.subject);
                        cm_.composeBody.clear();
                        cm_.composeType = (m.type == "EMAIL") ? "EMAIL" : "SMS";
                        navigateToRoute("message_compose");
                        break;
                    }
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_TEMPLATES: {
            const auto& t = messageTemplatesList();
            const int32_t count = static_cast<int32_t>(t.size());
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (!cm_.composeBody.empty()) cm_.composeBody += " ";
                cm_.composeBody += t[static_cast<size_t>(sel)];
                popBackAndSync();
                showToast("Template inserted", nowMs);
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_SETTINGS: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 4); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 4); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    cm_.deliveryReports = !cm_.deliveryReports;
                    core_.db_.setSetting("delivery_reports", cm_.deliveryReports ? "1" : "0");
                    showToast(cm_.deliveryReports ? "Reports: On" : "Reports: Off", nowMs);
                } else if (sel == 1) {
                    openTextInput(TextInputConfig{"Message centre", cm_.msgCentreNumber, "+91...", NokiaInputService::kTypePhone, 24, false, false, ""}, [this](const std::string& v) {
                        cm_.msgCentreNumber = v;
                        core_.db_.setSetting("msg_centre", v);
                        showToast("Saved");
                    });
                } else if (sel == 2) {
                    openTextInput(TextInputConfig{"Voice mailbox", cm_.voiceMailboxNumber, "121", NokiaInputService::kTypePhone, 24, false, false, ""}, [this](const std::string& v) {
                        cm_.voiceMailboxNumber = v;
                        core_.db_.setSetting("voice_mailbox", v);
                        showToast("Saved");
                    });
                } else if (sel == 3) {
                    showToast("Encoding: GSM-7 / UCS-2", nowMs);
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::SERVICE_COMMANDS: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 4); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 4); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                static constexpr const char* kUssd[4] = {"*123#", "*121#", "*#06#", "Custom USSD..."};
                auto runUssd = [this](const std::string& cmd) {
                    cm_.ussdCommand = cmd;
                    char respBuf[1024]{};
                    if (core_.hal_.telephony.send_ussd != nullptr) {
                        if (core_.hal_.telephony.send_ussd(core_.hal_.user_ctx, 0, cmd.c_str(), respBuf, sizeof(respBuf))) {
                            cm_.ussdResponse = respBuf[0] != '\0' ? std::string(respBuf) : ("USSD sent: " + cmd);
                            openConfirmDialog("USSD Response", cm_.ussdResponse, nullptr);
                        } else {
                            cm_.ussdResponse = "USSD failed or unsupported.";
                            openConfirmDialog("USSD Error", cm_.ussdResponse, nullptr);
                        }
                        return;
                    }
                    if (core_.hal_.host.request_action != nullptr) {
                        core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_SEND_USSD, cmd.c_str(), "");
                        cm_.ussdResponse = "Sent request: " + cmd;
                        openConfirmDialog("USSD", cm_.ussdResponse, nullptr);
                    } else {
                        cm_.ussdResponse = "USSD unavailable on this device.";
                        openConfirmDialog("USSD Error", cm_.ussdResponse, nullptr);
                    }
                };
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 3) {
                    openTextInput(TextInputConfig{"Service command", cm_.ussdCommand, "*123#", NokiaInputService::kTypePhone, 32, false, false, ""}, [runUssd](const std::string& cmd) {
                        if (!cmd.empty()) runUssd(cmd);
                    });
                } else {
                    if (sel == 2) {
                        showImeiDialog();
                    } else {
                        runUssd(kUssd[sel]);
                    }
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::INSTANT_MESSAGING: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 3); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 3); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) {
                    openTextInput(TextInputConfig{"Chat handle", cm_.imHandle, "Username", NokiaInputService::kTypeText, 40, false, false, ""}, [this](const std::string& v) {
                        cm_.imHandle = v;
                    });
                } else {
                    openTextInput(TextInputConfig{"Send chat message", "", "Message", NokiaInputService::kTypeText, 240, false, false, ""}, [this](const std::string& v) {
                        if (!cm_.imHistory.empty()) cm_.imHistory += "\n";
                        cm_.imHistory += "Me -> " + cm_.imHandle + ": " + v;
                        DbMessage m;
                        m.folder = "SENT";
                        m.senderOrRecipient = cm_.imHandle;
                        m.body = v;
                        m.type = "CHAT";
                        m.isRead = true;
                        m.timestamp = static_cast<int64_t>(core_.halMonotonicMs());
                        core_.db_.insertMessage(m);
                        showToast("Sent");
                    });
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::VOICE_MAILBOX: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 2); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 2); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_CALL) {
                if (core_.uiEngine_.currentSelectedIndex() == 0 || code == NOKIA_KEY_CALL) {
                    startCall(cm_.voiceMailboxNumber, nowMs);
                } else {
                    openTextInput(TextInputConfig{"Voice mailbox number", cm_.voiceMailboxNumber, "121", NokiaInputService::kTypePhone, 24, false, false, ""}, [this](const std::string& v) {
                        cm_.voiceMailboxNumber = v;
                        core_.db_.setSetting("voice_mailbox", v);
                        showToast("Saved");
                    });
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MAIL_HOME: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 5); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 5); return true; }
            if (code == NOKIA_KEY_SELECT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                if (sel == 0) { cm_.editingDraftId = 0; cm_.composeType = "EMAIL"; navigateToRoute("message_compose"); }
                else if (sel == 1) navigateToRoute("message_folder_inbox");
                else if (sel == 2) navigateToRoute("message_folder_sent");
                else if (sel == 3) navigateToRoute("message_folder_drafts");
                else if (sel == 4) navigateToRoute("email_settings");
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::EMAIL_SETTINGS: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 8); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 8); return true; }
            if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
                const int32_t sel = core_.uiEngine_.currentSelectedIndex();
                auto saveSmtp = [this]() {
                    core_.mailService_.setSmtpConfig(cm_.smtpConfig);
                    if (core_.db_.isOpen()) {
                        core_.db_.setSetting("smtp_email", cm_.smtpConfig.senderEmail);
                        core_.db_.setSetting("smtp_name", cm_.smtpConfig.senderName);
                        core_.db_.setSetting("smtp_host", cm_.smtpConfig.smtpHost);
                        core_.db_.setSetting("smtp_port", std::to_string(cm_.smtpConfig.smtpPort));
                        core_.db_.setSetting("smtp_user", cm_.smtpConfig.username);
                        core_.db_.setSetting("smtp_pass", cm_.smtpConfig.password);
                        core_.db_.setSetting("smtp_sec", std::to_string(static_cast<int32_t>(cm_.smtpConfig.security)));
                    }
                    showToast("Email settings saved");
                };
                if (sel == 0) {
                    openTextInput(TextInputConfig{"Email address", cm_.smtpConfig.senderEmail, "user@domain.com", NokiaInputService::kTypeEmail, 96, false, false, ""}, [this, saveSmtp](const std::string& v) {
                        cm_.smtpConfig.senderEmail = v; saveSmtp();
                    });
                } else if (sel == 1) {
                    openTextInput(TextInputConfig{"Display name", cm_.smtpConfig.senderName, "Your name", NokiaInputService::kTypeText, 64, false, false, ""}, [this, saveSmtp](const std::string& v) {
                        cm_.smtpConfig.senderName = v; saveSmtp();
                    });
                } else if (sel == 2) {
                    openTextInput(TextInputConfig{"SMTP Server", cm_.smtpConfig.smtpHost, "smtp.gmail.com", NokiaInputService::kTypeUrl, 96, false, false, ""}, [this, saveSmtp](const std::string& v) {
                        cm_.smtpConfig.smtpHost = v; saveSmtp();
                    });
                } else if (sel == 3) {
                    openTextInput(TextInputConfig{"SMTP Port", std::to_string(cm_.smtpConfig.smtpPort), "587", NokiaInputService::kTypeNumber, 6, false, false, ""}, [this, saveSmtp](const std::string& v) {
                        try { cm_.smtpConfig.smtpPort = std::clamp(std::stoi(v), 1, 65535); } catch (...) {}
                        saveSmtp();
                    });
                } else if (sel == 4) {
                    if (cm_.smtpConfig.security == NOKIA_SMTP_SEC_STARTTLS) cm_.smtpConfig.security = NOKIA_SMTP_SEC_SSL_TLS;
                    else if (cm_.smtpConfig.security == NOKIA_SMTP_SEC_SSL_TLS) cm_.smtpConfig.security = NOKIA_SMTP_SEC_NONE;
                    else cm_.smtpConfig.security = NOKIA_SMTP_SEC_STARTTLS;
                    saveSmtp();
                } else if (sel == 5) {
                    openTextInput(TextInputConfig{"Username", cm_.smtpConfig.username, "Username", NokiaInputService::kTypeEmail, 96, false, false, ""}, [this, saveSmtp](const std::string& v) {
                        cm_.smtpConfig.username = v; saveSmtp();
                    });
                } else if (sel == 6) {
                    openTextInput(TextInputConfig{"Password", cm_.smtpConfig.password, "App password", NokiaInputService::kTypePassword, 96, false, true, ""}, [this, saveSmtp](const std::string& v) {
                        cm_.smtpConfig.password = v; saveSmtp();
                    });
                } else if (sel == 7) {
                    openTextInput(TextInputConfig{"IMAP Server", core_.db_.getSetting("imap_host", ""), "imap.gmail.com", NokiaInputService::kTypeUrl, 96, false, false, ""}, [this](const std::string& v) {
                        core_.db_.setSetting("imap_host", v);
                        showToast("IMAP host saved");
                    });
                }
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CALL_LOG_LIST: {
            const auto logs = filteredCallLogs(core_.db_, cm_.callLogFilter);
            const int32_t count = std::max<int32_t>(1, static_cast<int32_t>(logs.size()));
            core_.uiEngine_.setItemCount(count);
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) { openContactsMsgOptions(sid); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, count); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, count); return true; }
            if ((code == NOKIA_KEY_CALL || code == NOKIA_KEY_SELECT) && !logs.empty()) {
                const int32_t sel = std::clamp<int32_t>(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(logs.size()) - 1);
                startCall(logs[static_cast<size_t>(sel)].number, nowMs);
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::CALL_TIMERS: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 4); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 4); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT || code == NOKIA_KEY_SELECT) {
                openConfirmDialog("Reset timers", "Reset all call timers to zero?", [this]() {
                    cm_.totalDialledSec = 0;
                    cm_.totalReceivedSec = 0;
                    showToast("Timers cleared");
                });
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::DATA_COUNTERS: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_UP) { (void)core_.uiEngine_.moveSelection(-1, 4); return true; }
            if (code == NOKIA_KEY_DOWN) { (void)core_.uiEngine_.moveSelection(1, 4); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT || code == NOKIA_KEY_SELECT) {
                openConfirmDialog("Reset counters", "Reset packet data counters?", [this]() {
                    cm_.dataSentKb = 0;
                    cm_.dataRecvKb = 0;
                    showToast("Counters cleared");
                });
                return true;
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_LOG: {
            if (code == NOKIA_KEY_SOFT_RIGHT) { popBackAndSync(); return true; }
            if (code == NOKIA_KEY_SOFT_LEFT) {
                openConfirmDialog("Clear message log", "Erase sent/received message history?", [this]() {
                    core_.db_.clearAllMessages();
                    showToast("Message log cleared");
                });
                return true;
            }
            return true;
        }

        default:
            return false;
    }
}

bool NokiaOsRuntime::renderContactsMsgScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const {
    switch (sid) {
        case NokiaUiScreenId::CONTACTS_LIST: {
            out.mode = 1;
            out.headerTitle = cm_.contactSearchQuery.empty() ? "Contacts" : ("Search: " + cm_.contactSearchQuery);
            out.showChevrons = true;
            out.rowLabels.push_back("+ Add new contact");
            out.rowValues.push_back("");
            const auto list = filteredContacts(core_.db_, cm_.contactSearchQuery);
            for (const auto& c : list) {
                out.rowLabels.push_back(c.name.empty() ? c.phone : c.name);
                out.rowValues.push_back(c.phone);
            }
            return true;
        }

        case NokiaUiScreenId::CONTACT_DETAIL: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = "Contact details";
            DbContact found;
            for (const auto& c : core_.db_.listContacts()) {
                if (c.id == cm_.selectedContactId) { found = c; break; }
            }
            out.rowLabels = {"Name", "Mobile", "Other", "Email", "Group", "Memory"};
            out.rowValues = {
                found.name.empty() ? "Contact" : found.name,
                found.phone.empty() ? "-" : found.phone,
                found.phone2.empty() ? "-" : found.phone2,
                found.email.empty() ? "-" : found.email,
                found.groupName,
                found.storage
            };
            return true;
        }

        case NokiaUiScreenId::CONTACT_EDIT: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = cm_.editingNewContact ? "Add contact" : "Edit contact";
            out.rowLabels = {"Name", "Mobile", "Other", "Email", "Group", "Memory"};
            out.rowValues = {
                cm_.editingContact.name.empty() ? "<Enter name>" : cm_.editingContact.name,
                cm_.editingContact.phone.empty() ? "<Enter number>" : cm_.editingContact.phone,
                cm_.editingContact.phone2.empty() ? "-" : cm_.editingContact.phone2,
                cm_.editingContact.email.empty() ? "-" : cm_.editingContact.email,
                cm_.editingContact.groupName,
                cm_.editingContact.storage
            };
            return true;
        }

        case NokiaUiScreenId::CONTACT_GROUPS: {
            out.mode = 1;
            out.headerTitle = "Groups";
            out.showChevrons = true;
            const auto contacts = core_.db_.listContacts();
            for (const auto& g : contactGroupNames()) {
                int32_t cnt = 0;
                for (const auto& c : contacts) {
                    if (c.groupName == g) ++cnt;
                }
                out.rowLabels.push_back(g);
                out.rowValues.push_back(std::to_string(cnt));
            }
            return true;
        }

        case NokiaUiScreenId::SPEED_DIAL: {
            out.mode = 1;
            out.headerTitle = "Speed dials";
            const auto contacts = core_.db_.listContacts();
            for (int32_t k = 2; k <= 9; ++k) {
                std::string assigned = "<Empty>";
                for (const auto& c : contacts) {
                    if (c.speedDialKey.has_value() && *c.speedDialKey == k) {
                        assigned = c.name.empty() ? c.phone : c.name;
                        break;
                    }
                }
                out.rowLabels.push_back("Key " + std::to_string(k));
                out.rowValues.push_back(assigned);
            }
            return true;
        }

        case NokiaUiScreenId::BUSINESS_CARD: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = "My business card";
            out.rowLabels = {"Name", "Phone", "Email"};
            out.rowValues = {
                core_.db_.getSetting("owner_name", "Nokia User"),
                core_.db_.getSetting("owner_phone", "+919820001122"),
                core_.db_.getSetting("owner_email", "user@nokia.local")
            };
            return true;
        }

        case NokiaUiScreenId::CONTACT_MEMORY: {
            out.mode = 1;
            out.headerTitle = "Contact memory";
            const auto list = core_.db_.listContacts();
            int32_t simCnt = 0;
            int32_t phoneCnt = 0;
            for (const auto& c : list) {
                if (c.storage == "SIM") ++simCnt;
                else ++phoneCnt;
            }
            out.rowLabels = {"Phone contacts", "SIM contacts", "Total saved", "Free capacity"};
            out.rowValues = {
                std::to_string(phoneCnt) + " / 1000",
                std::to_string(simCnt) + " / 250",
                std::to_string(list.size()),
                std::to_string(std::max<int32_t>(0, 1000 - phoneCnt))
            };
            out.rowBarPercents = {
                std::clamp<int32_t>((phoneCnt * 100) / 1000, 1, 100),
                std::clamp<int32_t>((simCnt * 100) / 250, 0, 100),
                -1, -1
            };
            return true;
        }

        case NokiaUiScreenId::MESSAGE_COMPOSE: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = (cm_.composeType == "EMAIL") ? "Write email" : "Write message";
            const auto metrics = NokiaOsCore::telCalculateSmsSegments(cm_.composeBody);
            out.headerBadge = std::to_string(metrics.totalChars) + "/" + std::to_string(metrics.parts);
            if (cm_.composeType == "EMAIL") {
                out.rowLabels = {"To", "Text", "Subject", "Send Email"};
                out.rowValues = {
                    cm_.composeTo.empty() ? "<Recipient>" : cm_.composeTo,
                    cm_.composeBody.empty() ? "<Write text>" : cm_.composeBody,
                    cm_.composeSubject.empty() ? "<Subject>" : cm_.composeSubject,
                    "Send now"
                };
            } else if (cm_.composeType == "MMS" || cm_.composeType == "AUDIO") {
                out.rowLabels = {"To", "Text", "Attachment", "Send " + cm_.composeType};
                out.rowValues = {
                    cm_.composeTo.empty() ? "<Recipient>" : cm_.composeTo,
                    cm_.composeBody.empty() ? "<Write text>" : cm_.composeBody,
                    cm_.composeAttName.empty() ? "None" : (cm_.composeAttName + " (" + std::to_string(cm_.composeAttSizeKb) + "KB)"),
                    "Send now"
                };
            } else {
                out.rowLabels = {"To", "Text", "Send " + cm_.composeType};
                out.rowValues = {
                    cm_.composeTo.empty() ? "<Recipient>" : cm_.composeTo,
                    cm_.composeBody.empty() ? "<Write text>" : cm_.composeBody,
                    "Send now"
                };
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_SEND_TO: {
            out.mode = 1;
            out.headerTitle = "Send to";
            out.rowLabels.push_back("Enter phone / email");
            out.rowValues.push_back(cm_.composeTo);
            for (const auto& c : core_.db_.listContacts()) {
                out.rowLabels.push_back(c.name.empty() ? c.phone : c.name);
                out.rowValues.push_back((cm_.composeType == "EMAIL" && !c.email.empty()) ? c.email : c.phone);
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_FOLDER: {
            out.mode = 1;
            out.headerTitle = cm_.activeMsgFolder;
            const auto msgs = messagesInFolder(core_.db_, cm_.activeMsgFolder);
            if (msgs.empty()) {
                out.rowLabels = {"No messages"};
                out.rowValues = {""};
            } else {
                for (const auto& m : msgs) {
                    const std::string title = m.senderOrRecipient.empty() ? "(Unknown)" : m.senderOrRecipient;
                    out.rowLabels.push_back((m.isRead ? "" : "* ") + title);
                    out.rowValues.push_back(m.body.substr(0, 28));
                }
            }
            return true;
        }

        case NokiaUiScreenId::MESSAGE_READ: {
            out.mode = 2;
            out.headerTitle = "Message";
            DbMessage msg;
            for (const auto& m : core_.db_.listMessages()) {
                if (m.id == cm_.selectedMsgId) { msg = m; break; }
            }
            out.headerBadge = msg.type;
            out.bodyText = "From/To: " + msg.senderOrRecipient + "\n";
            if (!msg.subject.empty()) out.bodyText += "Sub: " + msg.subject + "\n";
            if (!msg.attachmentName.empty()) out.bodyText += "File: " + msg.attachmentName + "\n";
            out.bodyText += "\n" + msg.body;
            return true;
        }

        case NokiaUiScreenId::MESSAGE_TEMPLATES: {
            out.mode = 1;
            out.headerTitle = "Templates";
            out.rowLabels = messageTemplatesList();
            return true;
        }

        case NokiaUiScreenId::MESSAGE_SETTINGS: {
            out.mode = 1;
            out.headerTitle = "Message settings";
            out.rowLabels = {"Delivery reports", "Message centre", "Voice mailbox", "Character support"};
            out.rowValues = {
                cm_.deliveryReports ? "Yes" : "No",
                cm_.msgCentreNumber,
                cm_.voiceMailboxNumber,
                "Full (UCS-2)"
            };
            return true;
        }

        case NokiaUiScreenId::SERVICE_COMMANDS: {
            out.mode = 1;
            out.headerTitle = "Service commands";
            out.rowLabels = {"Balance check", "SIM Info", "Show IMEI", "Custom USSD"};
            out.rowValues = {"*123#", "*121#", "*#06#", cm_.ussdCommand};
            return true;
        }

        case NokiaUiScreenId::INSTANT_MESSAGING: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = "Chat";
            out.rowLabels = {"Recipient handle", "Write message", "Recent log"};
            out.rowValues = {
                cm_.imHandle,
                "Tap Select to chat",
                cm_.imHistory.empty() ? "No active chat" : cm_.imHistory
            };
            return true;
        }

        case NokiaUiScreenId::VOICE_MAILBOX: {
            out.mode = 1;
            out.headerTitle = "Voice mailbox";
            out.rowLabels = {"Listen to voice msgs", "Voice mailbox number"};
            out.rowValues = {"Call " + cm_.voiceMailboxNumber, cm_.voiceMailboxNumber};
            return true;
        }

        case NokiaUiScreenId::MAIL_HOME: {
            out.mode = 1;
            out.headerTitle = "Email";
            out.showChevrons = true;
            out.headerBadge = core_.isMailSmtpConfigured() ? "SMTP" : "Setup";
            out.rowLabels = {"Write email", "Inbox", "Sent", "Drafts", "SMTP settings"};
            out.rowValues = {
                "",
                std::to_string(messagesInFolder(core_.db_, "INBOX").size()),
                std::to_string(messagesInFolder(core_.db_, "SENT").size()),
                std::to_string(messagesInFolder(core_.db_, "DRAFTS").size()),
                cm_.smtpConfig.smtpHost.empty() ? "Not configured" : cm_.smtpConfig.smtpHost
            };
            return true;
        }

        case NokiaUiScreenId::EMAIL_SETTINGS: {
            out.mode = 1;
            out.stackedForm = true;
            out.headerTitle = "Email Settings";
            const std::string imapHost = core_.db_.getSetting("imap_host", "");
            out.rowLabels = {"Email", "Sender name", "SMTP Host", "Port", "Security", "Username", "Password", "IMAP Host"};
            out.rowValues = {
                cm_.smtpConfig.senderEmail.empty() ? "<Required>" : cm_.smtpConfig.senderEmail,
                cm_.smtpConfig.senderName,
                cm_.smtpConfig.smtpHost.empty() ? "<smtp.host>" : cm_.smtpConfig.smtpHost,
                std::to_string(cm_.smtpConfig.smtpPort),
                NokiaMailService::securityLabel(cm_.smtpConfig.security),
                cm_.smtpConfig.username.empty() ? "<Optional>" : cm_.smtpConfig.username,
                cm_.smtpConfig.password.empty() ? "<None>" : "******",
                imapHost.empty() ? "<auto imap.*>" : imapHost
            };
            return true;
        }

        case NokiaUiScreenId::CALL_LOG_LIST: {
            out.mode = 1;
            if (cm_.callLogFilter == "MISSED") out.headerTitle = "Missed calls";
            else if (cm_.callLogFilter == "RECEIVED") out.headerTitle = "Received calls";
            else out.headerTitle = "Dialled numbers";
            const auto logs = filteredCallLogs(core_.db_, cm_.callLogFilter);
            if (logs.empty()) {
                out.rowLabels = {"No entries"};
                out.rowValues = {""};
            } else {
                for (const auto& l : logs) {
                    out.rowLabels.push_back(l.name.empty() ? l.number : l.name);
                    out.rowValues.push_back(l.name.empty() ? formatDurationHms(l.durationSeconds) : l.number);
                }
            }
            return true;
        }

        case NokiaUiScreenId::CALL_TIMERS: {
            out.mode = 1;
            out.headerTitle = "Call timers";
            out.rowLabels = {"Dialled calls", "Received calls", "All calls", "Life timer"};
            out.rowValues = {
                formatDurationHms(cm_.totalDialledSec),
                formatDurationHms(cm_.totalReceivedSec),
                formatDurationHms(cm_.totalDialledSec + cm_.totalReceivedSec),
                formatDurationHms(cm_.totalDialledSec + cm_.totalReceivedSec + 420)
            };
            return true;
        }

        case NokiaUiScreenId::DATA_COUNTERS: {
            out.mode = 1;
            out.headerTitle = "Packet data";
            out.rowLabels = {"All sent data", "All received data", "Total data", "Status"};
            out.rowValues = {
                std::to_string(cm_.dataSentKb) + " KB",
                std::to_string(cm_.dataRecvKb) + " KB",
                std::to_string(cm_.dataSentKb + cm_.dataRecvKb) + " KB",
                flightMode_ ? "Offline" : "Active"
            };
            return true;
        }

        case NokiaUiScreenId::MESSAGE_LOG: {
            out.mode = 1;
            out.headerTitle = "Message log";
            const auto sent = messagesInFolder(core_.db_, "SENT");
            const auto inbox = messagesInFolder(core_.db_, "INBOX");
            out.rowLabels = {"Messages sent", "Messages received", "Delivery reports"};
            out.rowValues = {
                std::to_string(sent.size()),
                std::to_string(inbox.size()),
                cm_.deliveryReports ? "On" : "Off"
            };
            return true;
        }

        default:
            return false;
    }
}

} // namespace nokia
