cmake_minimum_required(VERSION 3.22)
project(nokia_s40_os LANGUAGES C CXX)

option(NOKIA_ENABLE_WPE "Enable WPE WebKit browser backend on Linux" ON)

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

# 2. Pure C++20 Main OS Core + Adaptive Display Engine (completely Android-independent & engine-free)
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

# 4. WPE WebKit Backend (isolated behind IBrowserEngine)
add_library(nokia_browser_wpe STATIC
    browser/backends/wpe/WpeWebKitEngine.cpp
)
target_include_directories(nokia_browser_wpe PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/browser/backends/wpe
    ${CMAKE_CURRENT_SOURCE_DIR}/browser/include
)
target_compile_features(nokia_browser_wpe PUBLIC cxx_std_20)
set_target_properties(nokia_browser_wpe PROPERTIES
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_link_libraries(nokia_browser_wpe
    PUBLIC nokia_browser_core
    PRIVATE nokia_compiler_warnings
)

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
            nokia_browser_wpe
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
        platform/linux/linux_browser_host.cpp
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
            nokia_browser_core
            nokia_browser_wpe
            nokia_compiler_warnings
            ${CMAKE_DL_LIBS}
    )
    if(linux-egl-lib AND linux-gles3-lib AND linux-egl-inc AND linux-gles3-inc)
        target_compile_definitions(nokia_os_runner PRIVATE NOKIA_HAS_LINUX_GLES3=1)
        target_include_directories(nokia_os_runner PRIVATE ${linux-egl-inc} ${linux-gles3-inc})
        target_link_libraries(nokia_os_runner PRIVATE ${linux-egl-lib} ${linux-gles3-lib})
    endif()

    if(NOKIA_ENABLE_WPE)
        find_package(PkgConfig QUIET)
        if(PkgConfig_FOUND)
            pkg_check_modules(WPE_WEBKIT_2_0 QUIET IMPORTED_TARGET wpe-webkit-2.0)
            if(WPE_WEBKIT_2_0_FOUND)
                set(NOKIA_WPE_WEBKIT_PKG PkgConfig::WPE_WEBKIT_2_0)
                set(NOKIA_WPE_IS_API_2_0 ON)
            else()
                pkg_check_modules(WPE_WEBKIT_1_1 QUIET IMPORTED_TARGET wpe-webkit-1.1)
                if(WPE_WEBKIT_1_1_FOUND)
                    set(NOKIA_WPE_WEBKIT_PKG PkgConfig::WPE_WEBKIT_1_1)
                else()
                    pkg_check_modules(WPE_WEBKIT_1_0 QUIET IMPORTED_TARGET wpe-webkit-1.0)
                    if(WPE_WEBKIT_1_0_FOUND)
                        set(NOKIA_WPE_WEBKIT_PKG PkgConfig::WPE_WEBKIT_1_0)
                    endif()
                endif()
            endif()
            pkg_check_modules(WPE_FDO QUIET IMPORTED_TARGET wpebackend-fdo-1.0)
            pkg_check_modules(WPE_CORE QUIET IMPORTED_TARGET wpe-1.0)
            pkg_check_modules(WPE_WL QUIET IMPORTED_TARGET wayland-server)
            pkg_check_modules(WPE_GLIB QUIET IMPORTED_TARGET glib-2.0)

            if(NOKIA_WPE_WEBKIT_PKG AND WPE_FDO_FOUND AND WPE_CORE_FOUND AND WPE_WL_FOUND AND WPE_GLIB_FOUND)
                add_library(nokia_wpe_webkit SHARED
                    browser/backends/wpe/wrappers/nokia_wpe_wrapper.cpp
                )
                target_compile_definitions(nokia_wpe_webkit PRIVATE NOKIA_HAS_WPE_WEBKIT=1)
                if(NOKIA_WPE_IS_API_2_0)
                    target_compile_definitions(nokia_wpe_webkit PRIVATE NOKIA_WPE_API_2_0=1)
                endif()
                target_compile_features(nokia_wpe_webkit PRIVATE cxx_std_20)
                set_target_properties(nokia_wpe_webkit PROPERTIES
                    CXX_STANDARD_REQUIRED ON
                    CXX_EXTENSIONS OFF
                    BUILD_RPATH "$ORIGIN"
                    INSTALL_RPATH "$ORIGIN"
                )
                target_include_directories(nokia_wpe_webkit PRIVATE
                    ${CMAKE_CURRENT_SOURCE_DIR}/browser/backends/wpe
                    ${CMAKE_CURRENT_SOURCE_DIR}/hal
                )
                target_link_libraries(nokia_wpe_webkit PRIVATE
                    nokia_hal
                    nokia_compiler_warnings
                    ${NOKIA_WPE_WEBKIT_PKG}
                    PkgConfig::WPE_FDO
                    PkgConfig::WPE_CORE
                    PkgConfig::WPE_WL
                    PkgConfig::WPE_GLIB
                    Threads::Threads
                )
            endif()
        endif()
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
                nokia_browser_wpe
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
            nokia_compiler_warnings
            ${log-lib}
            ${jnigraphics-lib}
            ${android-lib}
            ${egl-lib}
            ${gles3-lib}
    )
endif()
