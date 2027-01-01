#ifndef NOKIA_LINUX_BROWSER_HOST_HPP
#define NOKIA_LINUX_BROWSER_HOST_HPP

#include <cstdint>
#include <memory>
#include <string>

#include "../../browser/include/NokiaBrowserEngine.hpp"
#include "../../browser/include/NokiaBrowserTypes.hpp"

namespace nokia::linux_host {

class LinuxBrowserHost {
public:
    LinuxBrowserHost();
    ~LinuxBrowserHost();

    LinuxBrowserHost(const LinuxBrowserHost&) = delete;
    LinuxBrowserHost& operator=(const LinuxBrowserHost&) = delete;

    void setHostObserver(nokia::browser::IBrowserHostObserver* observer);
    bool start(int32_t targetRamMb, const std::string& initialUrl, int32_t widthPx = 0, int32_t heightPx = 0, float scale = 1.0f);
    void stop();
    bool isStarted() const noexcept;
    bool navigate(const std::string& url);
    void handleKeyEvent(int32_t keyCode, bool pressed, bool isLongPress = false);
    void sendPointerEvent(float normX, float normY, int32_t eventKind);
    void scrollBy(int32_t dxPx, int32_t dyPx);
    void scrollToEdge(bool bottom);
    void activateNode(int32_t nodeId, float normX, float normY);
    void scanFocusNodes();
    void inspectAtPointer(float normX, float normY);
    void injectText(const std::string& text, bool replaceAll);
    void readSelection();
    void setDownloadDirectory(const std::string& dirPath);
    void clearBrowsingData();
    bool openGmailApp(const std::string& gmailUrl = "https://mail.google.com/");
    void pollHardwareKeypad();
    bool copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx);

    [[nodiscard]] nokia::browser::BrowserCursorKind cursorKind(
        bool isLoading,
        bool isEditable,
        bool isInteractive
    ) const noexcept;
    [[nodiscard]] bool isEngineReady() const noexcept;
    [[nodiscard]] const std::string& activeBackendName() const noexcept;
    [[nodiscard]] const std::string& engineLoadStatus() const noexcept;

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
};

} // namespace nokia::linux_host

#endif // NOKIA_LINUX_BROWSER_HOST_HPP
