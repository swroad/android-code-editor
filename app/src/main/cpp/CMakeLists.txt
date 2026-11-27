cmake_minimum_required(VERSION 3.22.1)
project(pocketcode_native C)

# Native executables are packaged as lib<name>.so so that Android installs them into
# nativeLibraryDir, the only app location from which executing files is allowed.
function(pocket_executable target name)
    set_target_properties(${target} PROPERTIES OUTPUT_NAME "${name}" PREFIX "lib" SUFFIX ".so")
    target_link_options(${target} PRIVATE "-Wl,-z,max-page-size=16384")
endfunction()

set(THIRD_PARTY "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party")

# ---------------------------------------------------------------------------
# JNI helpers (pseudo-terminal pair for in-app runners)
# ---------------------------------------------------------------------------
add_library(pocketcode SHARED jni/pocket_jni.c)
target_link_libraries(pocketcode log)

# ---------------------------------------------------------------------------
# TinyCC  ->  libpocket_tcc.so (executable)
# ---------------------------------------------------------------------------
set(TCC_DIR "${THIRD_PARTY}/tinycc")
file(STRINGS "${TCC_DIR}/VERSION" TCC_VERSION LIMIT_COUNT 1)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(TCC_TRIPLET "aarch64-linux-android")
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(TCC_TRIPLET "x86_64-linux-android")
else()
    message(FATAL_ERROR "Unsupported ABI ${ANDROID_ABI}")
endif()
configure_file(tcc/config.h.in "${CMAKE_CURRENT_BINARY_DIR}/tcc/config.h" @ONLY)
add_executable(tcc_exe "${TCC_DIR}/tcc.c")
target_compile_definitions(tcc_exe PRIVATE ONE_SOURCE=1)
target_include_directories(tcc_exe PRIVATE "${CMAKE_CURRENT_BINARY_DIR}/tcc" "${TCC_DIR}")
target_compile_options(tcc_exe PRIVATE -O2 -fno-strict-aliasing -Wno-pointer-sign -Wno-sign-compare
        -Wno-unused-result -Wno-format-truncation -Wno-string-plus-int -Wno-deprecated-non-prototype)
target_link_libraries(tcc_exe m dl)
pocket_executable(tcc_exe "pocket_tcc")

# ---------------------------------------------------------------------------
# QuickJS-ng  ->  libpocket_qjs.so (executable)
# ---------------------------------------------------------------------------
set(QJS_DIR "${THIRD_PARTY}/quickjs-ng")
add_executable(qjs_exe
        "${QJS_DIR}/qjs.c"
        "${QJS_DIR}/gen/repl.c"
        "${QJS_DIR}/gen/standalone.c"
        "${QJS_DIR}/quickjs.c"
        "${QJS_DIR}/quickjs-libc.c"
        "${QJS_DIR}/libregexp.c"
        "${QJS_DIR}/libunicode.c"
        "${QJS_DIR}/dtoa.c")
target_include_directories(qjs_exe PRIVATE "${QJS_DIR}")
target_compile_definitions(qjs_exe PRIVATE _GNU_SOURCE QJS_BUILD_LIBC)
target_compile_options(qjs_exe PRIVATE -O2 -funsigned-char -Wno-implicit-fallthrough -Wno-sign-compare
        -Wno-missing-field-initializers -Wno-unused-parameter -Wno-unused-variable -Wno-unused-function)
target_link_libraries(qjs_exe m dl)
pocket_executable(qjs_exe "pocket_qjs")

# ---------------------------------------------------------------------------
# CPython launcher  ->  libpocket_python.so (executable linked to libpython3.x.so)
# ---------------------------------------------------------------------------
set(PY_ROOT "${PY_RUNTIME_DIR}/${ANDROID_ABI}")
if(NOT EXISTS "${PY_ROOT}/include/python${PY_VERSION}/Python.h")
    message(FATAL_ERROR "Python runtime not unpacked at ${PY_ROOT}. Run the preparePythonRuntime Gradle task.")
endif()
add_executable(python_exe launcher/python_launcher.c)
target_include_directories(python_exe PRIVATE "${PY_ROOT}/include/python${PY_VERSION}")
# Link by name: the library itself is packaged from the Python runtime's jniLibs.
target_link_directories(python_exe PRIVATE "${PY_ROOT}/jniLibs/${ANDROID_ABI}")
target_link_libraries(python_exe "python${PY_VERSION}")
pocket_executable(python_exe "pocket_python")
