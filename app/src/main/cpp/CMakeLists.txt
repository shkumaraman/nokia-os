cmake_minimum_required(VERSION 3.22)
project(nokia_s40_os LANGUAGES C CXX)

option(NOKIA_CHROMIUM_ROOT "Path to prebuilt Chromium Content API SDK root" "")
option(NOKIA_CEF_ROOT "Path to prebuilt CEF C API binary distribution (Linux/OS)" "")

# Shared strict warning baseline without forcing -Werror on downstream BSPs
add_library(nokia_compiler_warnings INTERFACE)
target_compile_options(nokia_compiler_warnings INTERFACE
    $<$<OR:$<C_COMPILER_ID:GNU>,$<C_COMPILER_ID:Clang>>:-Wall;-Wextra;-Wpedantic>
)

# 1. Pure C17 Hardware Abstraction Layer (C11-source-compatible, zero Android/JNI deps)
add_library(nokia_hal STATIC
    hal/nokia_hal_common.c
)
target_include_directories(nokia_hal PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/hal
)
target_compile_features(nokia_hal PUBLIC c_std_17)
set_target_properties(nokia_hal PROPERTIES
    C_STANDARD_REQUIRED ON
    C_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_link_libraries(nokia_hal PRIVATE nokia_compiler_warnings)

# 1b. Bundled SQLite3 C Amalgamation (portable file/in-memory DB across Android & Linux HALs)
add_library(nokia_sqlite3 STATIC
    third_party/sqlite3.c
)
target_include_directories(nokia_sqlite3 PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
)
target_compile_features(nokia_sqlite3 PUBLIC c_std_11)
target_compile_definitions(nokia_sqlite3 PRIVATE
    SQLITE_THREADSAFE=1
    SQLITE_OMIT_LOAD_EXTENSION=1
    SQLITE_DEFAULT_FOREIGN_KEYS=1
    SQLITE_DQS=0
)
set_target_properties(nokia_sqlite3 PROPERTIES
    C_STANDARD_REQUIRED ON
    C_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)

# 2. Pure C++20 Main OS Core + Adaptive Display Engine (completely Android-independent & Chromium-free)
add_library(nokia_os_core STATIC
    core/NokiaDisplayEngine.cpp
    core/NokiaOsCore.cpp
    core/NokiaDatabase.cpp
    core/NokiaCameraService.cpp
    core/NokiaFileManagerService.cpp
    core/NokiaMailService.cpp
    core/NokiaClipboard.cpp
    core/NokiaTextEditor.cpp
    core/NokiaAccessibility.cpp
    core/NokiaTelephonyService.cpp
    core/NokiaPermissionService.cpp
    core/NokiaRadioService.cpp
    core/NokiaMediaPlayerService.cpp
    core/NokiaPhotoEditorService.cpp
    core/NokiaImageCodec.cpp
    core/NokiaCalculatorService.cpp
    core/NokiaThemeService.cpp
    core/NokiaProfileService.cpp
    core/NokiaInputService.cpp
    core/NokiaInputController.cpp
    core/NokiaConnectivityService.cpp
    core/NokiaSettingsService.cpp
    core/NokiaStrings.cpp
    core/NokiaLocaleStrings.cpp
    core/NokiaEmergencyAlertService.cpp
    core/NokiaUiEngine.cpp
    core/NokiaFramebufferRenderer.cpp
    core/NokiaFbOverlays.cpp
    core/NokiaFontEngine.cpp
    core/NokiaGpos.cpp
    core/NokiaFbIcons.cpp
    core/NokiaJvmCore.cpp
    core/NokiaJvmInterpreter.cpp
    core/NokiaGpuEngine.cpp
    core/NokiaJvmGlesBinding.cpp
    core/NokiaOsRuntime.cpp
    core/NokiaAppContactsMsg.cpp
    core/NokiaAppSettingsConn.cpp
    core/NokiaAppMediaFiles.cpp
    core/NokiaAppOrganiserAppsWeb.cpp
)
target_include_directories(nokia_os_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/core
    ${CMAKE_CURRENT_SOURCE_DIR}/hal
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
)
target_compile_features(nokia_os_core PUBLIC cxx_std_20)
set_target_properties(nokia_os_core PROPERTIES
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_link_libraries(nokia_os_core
    PUBLIC nokia_hal
    PRIVATE nokia_sqlite3 nokia_compiler_warnings
)

# 3. Pure C++20 Nokia Browser Controller, D-Pad Spatial Focus & Keypad Input Adapter
add_library(nokia_browser_core STATIC
    browser/src/NokiaBrowserFocus.cpp
    browser/src/NokiaBrowserInput.cpp
    browser/src/NokiaBrowserController.cpp
)
target_include_directories(nokia_browser_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/browser/include
    ${CMAKE_CURRENT_SOURCE_DIR}/hal
)
target_compile_features(nokia_browser_core PUBLIC cxx_std_20)
set_target_properties(nokia_browser_core PROPERTIES
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_link_libraries(nokia_browser_core
    PUBLIC nokia_hal
    PRIVATE nokia_compiler_warnings
)

# 4. Chromium Content API Backend (isolated behind IBrowserEngine)
add_library(nokia_browser_chromium STATIC
    browser/backends/chromium/ChromiumMemoryPolicy.cpp
    browser/backends/chromium/ChromiumContentEngine.cpp
)
target_include_directories(nokia_browser_chromium PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/browser/backends/chromium
    ${CMAKE_CURRENT_SOURCE_DIR}/browser/include
)
target_compile_features(nokia_browser_chromium PUBLIC cxx_std_20)
set_target_properties(nokia_browser_chromium PROPERTIES
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_link_libraries(nokia_browser_chromium
    PUBLIC nokia_browser_core
    PRIVATE nokia_compiler_warnings
)
if(NOKIA_CHROMIUM_ROOT AND EXISTS "${NOKIA_CHROMIUM_ROOT}/include/content/public/browser/web_contents.h")
    target_compile_definitions(nokia_browser_chromium PUBLIC NOKIA_HAS_CHROMIUM_CONTENT=1)
    target_include_directories(nokia_browser_chromium PUBLIC "${NOKIA_CHROMIUM_ROOT}/include")
endif()

if(NOT ANDROID)
    add_library(nokia_hal_linux STATIC
        hal/linux/nokia_hal_linux.c
        hal/linux/nokia_platform_services_linux.c
    )
    target_include_directories(nokia_hal_linux PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/hal
    )
    target_compile_features(nokia_hal_linux PRIVATE c_std_17)
    target_compile_definitions(nokia_hal_linux PRIVATE _POSIX_C_SOURCE=200809L)
    set_target_properties(nokia_hal_linux PROPERTIES
        C_STANDARD_REQUIRED ON
        C_EXTENSIONS OFF
        POSITION_INDEPENDENT_CODE ON
    )
    find_package(Threads REQUIRED)
    target_link_libraries(nokia_hal_linux
        PUBLIC Threads::Threads
        PRIVATE nokia_compiler_warnings
    )

    find_library(linux-egl-lib EGL)
    find_library(linux-gles3-lib GLESv2)
    find_path(linux-egl-inc EGL/egl.h)
    find_path(linux-gles3-inc GLES3/gl3.h)

    add_library(nokia_os_linux SHARED
        platform/linux/nokia_linux_runtime.cpp
        platform/linux/linux_browser_host.cpp
        hal/linux/nokia_gpu_linux.cpp
    )
    target_compile_features(nokia_os_linux PRIVATE cxx_std_20)
    set_target_properties(nokia_os_linux PROPERTIES
        CXX_STANDARD_REQUIRED ON
        CXX_EXTENSIONS OFF
    )
    target_link_libraries(nokia_os_linux
        PRIVATE
            nokia_os_core
            nokia_hal
            nokia_hal_linux
            nokia_browser_core
            nokia_browser_chromium
            nokia_compiler_warnings
            ${CMAKE_DL_LIBS}
    )
    if(linux-egl-lib AND linux-gles3-lib AND linux-egl-inc AND linux-gles3-inc)
        target_compile_definitions(nokia_os_linux PRIVATE NOKIA_HAS_LINUX_GLES3=1)
        target_include_directories(nokia_os_linux PRIVATE ${linux-egl-inc} ${linux-gles3-inc})
        target_link_libraries(nokia_os_linux PRIVATE ${linux-egl-lib} ${linux-gles3-lib})
    endif()

    add_executable(nokia_os_runner
        platform/linux/nokia_linux_main.cpp
        hal/linux/nokia_gpu_linux.cpp
    )
    target_compile_features(nokia_os_runner PRIVATE cxx_std_20)
    set_target_properties(nokia_os_runner PROPERTIES
        CXX_STANDARD_REQUIRED ON
        CXX_EXTENSIONS OFF
    )
    target_link_libraries(nokia_os_runner
        PRIVATE
            nokia_os_core
            nokia_hal
            nokia_hal_linux
            nokia_compiler_warnings
    )
    if(linux-egl-lib AND linux-gles3-lib AND linux-egl-inc AND linux-gles3-inc)
        target_compile_definitions(nokia_os_runner PRIVATE NOKIA_HAS_LINUX_GLES3=1)
        target_include_directories(nokia_os_runner PRIVATE ${linux-egl-inc} ${linux-gles3-inc})
        target_link_libraries(nokia_os_runner PRIVATE ${linux-egl-lib} ${linux-gles3-lib})
    endif()

    if(NOKIA_CEF_ROOT AND EXISTS "${NOKIA_CEF_ROOT}/include/cef_app.h")
        add_library(nokia_chromium_content SHARED
            browser/backends/chromium/wrappers/nokia_cef_wrapper.cpp
        )
        target_compile_definitions(nokia_chromium_content PRIVATE NOKIA_HAS_CEF=1)
        target_compile_features(nokia_chromium_content PRIVATE cxx_std_20)
        set_target_properties(nokia_chromium_content PROPERTIES
            CXX_STANDARD_REQUIRED ON
            CXX_EXTENSIONS OFF
        )
        target_include_directories(nokia_chromium_content PRIVATE
            ${CMAKE_CURRENT_SOURCE_DIR}/browser/backends/chromium
            ${CMAKE_CURRENT_SOURCE_DIR}/hal
            ${NOKIA_CEF_ROOT}
        )
        find_library(cef-lib cef PATHS "${NOKIA_CEF_ROOT}/Release" "${NOKIA_CEF_ROOT}/Debug" "${NOKIA_CEF_ROOT}/lib")
        find_library(cef-wrapper-lib cef_dll_wrapper PATHS
            "${NOKIA_CEF_ROOT}/build/libcef_dll"
            "${NOKIA_CEF_ROOT}/build/libcef_dll_wrapper"
            "${NOKIA_CEF_ROOT}/Release"
            "${NOKIA_CEF_ROOT}/lib"
        )
        target_link_libraries(nokia_chromium_content PRIVATE nokia_hal nokia_compiler_warnings)
        if(cef-wrapper-lib)
            target_link_libraries(nokia_chromium_content PRIVATE ${cef-wrapper-lib})
        endif()
        if(cef-lib)
            target_link_libraries(nokia_chromium_content PRIVATE ${cef-lib})
        endif()
        set_target_properties(nokia_chromium_content PROPERTIES
            BUILD_RPATH "$ORIGIN"
            INSTALL_RPATH "$ORIGIN"
        )
    endif()

    include(CTest)
    if(BUILD_TESTING)
        add_executable(nokia_os_native_test
            tests/nokia_os_native_test.cpp
            hal/linux/nokia_gpu_linux.cpp
        )
        target_compile_features(nokia_os_native_test PRIVATE cxx_std_20)
        set_target_properties(nokia_os_native_test PROPERTIES
            CXX_STANDARD_REQUIRED ON
            CXX_EXTENSIONS OFF
        )
        target_link_libraries(nokia_os_native_test
            PRIVATE
                nokia_os_core
                nokia_hal
                nokia_hal_linux
                nokia_compiler_warnings
        )
        add_test(NAME nokia_os_native_test COMMAND nokia_os_native_test)

        add_executable(nokia_browser_native_test
            tests/nokia_browser_native_test.cpp
        )
        target_compile_features(nokia_browser_native_test PRIVATE cxx_std_20)
        set_target_properties(nokia_browser_native_test PROPERTIES
            CXX_STANDARD_REQUIRED ON
            CXX_EXTENSIONS OFF
        )
        target_link_libraries(nokia_browser_native_test
            PRIVATE
                nokia_browser_core
                nokia_browser_chromium
                nokia_hal
                nokia_compiler_warnings
        )
        add_test(NAME nokia_browser_native_test COMMAND nokia_browser_native_test)
    endif()
else()
    add_library(nokia_hal_android STATIC
        hal/android/nokia_hal_android.c
        hal/android/nokia_platform_services_android.c
    )
    target_include_directories(nokia_hal_android PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/hal
    )
    target_compile_features(nokia_hal_android PRIVATE c_std_17)
    target_compile_definitions(nokia_hal_android PRIVATE _POSIX_C_SOURCE=200809L)
    set_target_properties(nokia_hal_android PROPERTIES
        C_STANDARD_REQUIRED ON
        C_EXTENSIONS OFF
        POSITION_INDEPENDENT_CODE ON
    )
    find_package(Threads REQUIRED)
    target_link_libraries(nokia_hal_android
        PUBLIC Threads::Threads
        PRIVATE nokia_compiler_warnings
    )

    add_library(nokia_os SHARED
        platform/android/nokia_jni_bridge.cpp
        platform/android/nokia_host_jni.cpp
        platform/android/nokia_jvm_jni_bridge.cpp
        platform/android/browser_jni_bridge.cpp
        hal/android/nokia_gpu_android.cpp
    )
    target_compile_features(nokia_os PRIVATE cxx_std_20)
    set_target_properties(nokia_os PROPERTIES
        CXX_STANDARD_REQUIRED ON
        CXX_EXTENSIONS OFF
    )
    find_library(log-lib log)
    find_library(jnigraphics-lib jnigraphics)
    find_library(android-lib android)
    find_library(egl-lib EGL)
    find_library(gles3-lib GLESv3)
    target_link_libraries(nokia_os
        PRIVATE
            nokia_os_core
            nokia_hal
            nokia_hal_android
            nokia_browser_core
            nokia_browser_chromium
            nokia_compiler_warnings
            ${log-lib}
            ${jnigraphics-lib}
            ${android-lib}
            ${egl-lib}
            ${gles3-lib}
    )
endif()
