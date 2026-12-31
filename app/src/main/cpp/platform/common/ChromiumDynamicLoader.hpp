#ifndef NOKIA_CHROMIUM_DYNAMIC_LOADER_HPP
#define NOKIA_CHROMIUM_DYNAMIC_LOADER_HPP

#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/nokia_chromium_c_api.h"

#if defined(__linux__)
#include <dlfcn.h>
#endif
#include <string>

namespace nokia::platform {

class ChromiumDynamicLoader {
public:
    static constexpr const char* kDefaultLibraryName = "libnokia_chromium_content.so";
    static constexpr const char* kEntrySymbolName = "nokia_chromium_get_api_v1";

    ChromiumDynamicLoader() = default;
    ChromiumDynamicLoader(const ChromiumDynamicLoader&) = delete;
    ChromiumDynamicLoader& operator=(const ChromiumDynamicLoader&) = delete;

    ~ChromiumDynamicLoader() {
#if defined(__linux__)
        if (handle_ != nullptr) {
            dlclose(handle_);
            handle_ = nullptr;
        }
#endif
    }

    void unload(nokia::browser::ChromiumContentEngine* engine = nullptr) noexcept {
        if (engine != nullptr) {
            engine->detachPrebuiltApi();
        }
#if defined(__linux__)
        if (handle_ != nullptr) {
            dlclose(handle_);
            handle_ = nullptr;
        }
#endif
        setStatus("Prebuilt wrapper unloaded");
    }

    bool loadAndAttach(
        nokia::browser::ChromiumContentEngine& engine,
        const char* libraryName = kDefaultLibraryName
    ) noexcept {
#if !defined(__linux__)
        (void)engine;
        (void)libraryName;
        setStatus("Dynamic Chromium loader requires Linux");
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
            setStatus(std::string("Prebuilt wrapper not loaded (") + target +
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

        auto getter = reinterpret_cast<NokiaChromiumGetApiV1Fn>(rawSym);
        const NokiaChromiumApiTable* table = nullptr;
        if (!getter(&table) || !nokia::browser::ChromiumContentEngine::isValidApiTable(table)) {
            dlclose(handle);
            setStatus("Incompatible or invalid NokiaChromiumApiTable v1");
            return false;
        }

        if (!engine.attachPrebuiltApi(table)) {
            dlclose(handle);
            setStatus("Failed to attach NokiaChromiumApiTable v1");
            return false;
        }

        handle_ = handle;
        setStatus(std::string("Attached prebuilt Chromium wrapper: ") + target);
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
    std::string lastStatus_ = "Prebuilt wrapper not checked";
};

}

#endif
