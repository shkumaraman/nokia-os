#ifndef NOKIA_WPE_DYNAMIC_LOADER_HPP
#define NOKIA_WPE_DYNAMIC_LOADER_HPP

#include "../../browser/backends/wpe/WpeWebKitEngine.hpp"
#include "../../browser/backends/wpe/nokia_wpe_c_api.h"

#if defined(__linux__)
#include <dlfcn.h>
#endif
#include <string>

namespace nokia::platform {

class WpeDynamicLoader {
public:
    static constexpr const char* kDefaultLibraryName = "libnokia_wpe_webkit.so";
    static constexpr const char* kEntrySymbolName = "nokia_wpe_get_api_v1";

    WpeDynamicLoader() = default;
    WpeDynamicLoader(const WpeDynamicLoader&) = delete;
    WpeDynamicLoader& operator=(const WpeDynamicLoader&) = delete;

    ~WpeDynamicLoader() {
#if defined(__linux__)
        if (handle_ != nullptr) {
            dlclose(handle_);
            handle_ = nullptr;
        }
#endif
    }

    void unload(nokia::browser::WpeWebKitEngine* engine = nullptr) noexcept {
        if (engine != nullptr) {
            engine->detachPrebuiltApi();
        }
#if defined(__linux__)
        if (handle_ != nullptr) {
            dlclose(handle_);
            handle_ = nullptr;
        }
#endif
        setStatus("WPE WebKit plugin unloaded");
    }

    bool loadAndAttach(
        nokia::browser::WpeWebKitEngine& engine,
        const char* libraryName = kDefaultLibraryName
    ) noexcept {
#if !defined(__linux__)
        (void)engine;
        (void)libraryName;
        setStatus("Dynamic WPE WebKit loader requires Linux");
        return false;
#else
        if (handle_ != nullptr) {
            return true;
        }
        const char* target = (libraryName != nullptr && libraryName[0] != '\0')
            ? libraryName
            : kDefaultLibraryName;

        dlerror();
        void* handle = dlopen(target, RTLD_NOW | RTLD_LOCAL);
        if (handle == nullptr) {
            const char* err = dlerror();
            setStatus(std::string("WPE WebKit plugin not loaded (") + target +
                      (err ? std::string(": ") + err : std::string(")")));
            return false;
        }

        dlerror();
        void* rawSym = dlsym(handle, kEntrySymbolName);
        if (rawSym == nullptr) {
            const char* err = dlerror();
            dlclose(handle);
            setStatus(std::string("Missing symbol ") + kEntrySymbolName +
                      (err ? std::string(": ") + err : std::string("")));
            return false;
        }

        auto getter = reinterpret_cast<NokiaWpeGetApiV1Fn>(rawSym);
        const NokiaWpeApiTable* table = nullptr;
        if (!getter(&table) || !nokia::browser::WpeWebKitEngine::isValidApiTable(table)) {
            dlclose(handle);
            setStatus("Incompatible or invalid NokiaWpeApiTable v1");
            return false;
        }

        if (!engine.attachPrebuiltApi(table)) {
            dlclose(handle);
            setStatus("Failed to attach NokiaWpeApiTable v1");
            return false;
        }

        handle_ = handle;
        setStatus(std::string("Attached WPE WebKit plugin: ") + target);
        return true;
#endif
    }

    [[nodiscard]] bool isLoaded() const noexcept { return handle_ != nullptr; }
    [[nodiscard]] const std::string& lastStatus() const noexcept { return lastStatus_; }

private:
    void setStatus(std::string msg) noexcept {
        try {
            lastStatus_ = std::move(msg);
        } catch (...) {
        }
    }

    void* handle_ = nullptr;
    std::string lastStatus_ = "WPE WebKit plugin not checked";
};

} // namespace nokia::platform

#endif
