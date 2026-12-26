if(WIN32)
    add_definitions(-DNOMINMAX)
    set(GLSLVALIDATOR glslangValidator.exe)
else()
    set(GLSLVALIDATOR glslangValidator)
endif(WIN32)

file(GLOB_RECURSE GLSL_SHADERS CONFIGURE_DEPENDS "*.vert" "*.frag" "*.rgen" "*.rmiss" "*.rchit" "*.rahit" "*.comp")
list(FILTER GLSL_SHADERS EXCLUDE REGEX "world/ray_tracing/internal") # exclude world shaders
if(NOT PRISM_ENABLE_NRD)
    # They include a header NRD's own build writes.
    list(FILTER GLSL_SHADERS EXCLUDE REGEX "/world/nrd/")
endif()
file(GLOB_RECURSE GLSL_DEPENDS CONFIGURE_DEPENDS "../common/*.hpp" "../common/*.glsl" "util/*.glsl")

set(SPIRV_OUTPUT_PATH "${CMAKE_CURRENT_BINARY_DIR}/shaders")
file(MAKE_DIRECTORY ${SPIRV_OUTPUT_PATH})

set(SPIRV_OUTPUT_FILES "")

set(SHADER_FLAGS "$<$<CONFIG:Debug>:-g>" "$<$<CONFIG:Debug>:-Od>")

foreach(GLSL_SHADER ${GLSL_SHADERS})
    file(RELATIVE_PATH REL_PATH "${CMAKE_CURRENT_SOURCE_DIR}" "${GLSL_SHADER}")
    get_filename_component(REL_DIR "${REL_PATH}" DIRECTORY)
    get_filename_component(FILE_NAME "${GLSL_SHADER}" NAME_WE)
    get_filename_component(FILE_EXT "${GLSL_SHADER}" LAST_EXT)
    string(REPLACE "." "" FILE_TYPE "${FILE_EXT}")

    set(OUTPUT_DIR "${SPIRV_OUTPUT_PATH}/${REL_DIR}")
    set(SPIRV_FILE "${OUTPUT_DIR}/${FILE_NAME}_${FILE_TYPE}.spv")

    add_custom_command(
        OUTPUT "${SPIRV_FILE}"
        COMMAND ${CMAKE_COMMAND} -E make_directory "${OUTPUT_DIR}"
        COMMAND ${GLSLVALIDATOR} ${SHADER_FLAGS} -V "${GLSL_SHADER}" -o "${SPIRV_FILE}" --target-env vulkan1.4 -I${PROJECT_SOURCE_DIR}/src -I${CMAKE_CURRENT_SOURCE_DIR}/util -I${PROJECT_SOURCE_DIR}/extern/FidelityFX-SDK/sdk/include -I${CMAKE_CURRENT_SOURCE_DIR} -I${CMAKE_CURRENT_SOURCE_DIR}/world/ray_tracing/internal/radiante-pt
        DEPENDS "${GLSL_SHADER}" ${GLSL_DEPENDS}
        VERBATIM
        COMMAND_EXPAND_LISTS
    )

    list(APPEND SPIRV_OUTPUT_FILES "${SPIRV_FILE}")
endforeach()

add_custom_target(shaders ALL
    DEPENDS ${SPIRV_OUTPUT_FILES} ${GLSL_DEPENDS}
)

# radiante/v1/uniforms.glsl gives the engine's per-frame uniforms (WorldUBO and SkyUBO in common/shared.hpp) names of its
# own. The check stops the build when the two lay them out differently, so a member added on one side is added on the
# other. It needs Python 3 and spirv-dis (both in the Vulkan SDK's usual setups); without them it is skipped.
find_package(Python3 COMPONENTS Interpreter)
find_program(SPIRV_DIS spirv-dis HINTS "$ENV{VULKAN_SDK}/Bin" "$ENV{VULKAN_SDK}/bin")
if(Python3_Interpreter_FOUND AND SPIRV_DIS)
    set(V1_LAYOUT_STAMP "${CMAKE_CURRENT_BINARY_DIR}/check_v1_layout.stamp")
    add_custom_command(
        OUTPUT "${V1_LAYOUT_STAMP}"
        COMMAND ${Python3_EXECUTABLE} "${PROJECT_SOURCE_DIR}/src/tools/check_v1_layout.py" --glslang ${GLSLVALIDATOR}
                --spirv-dis "${SPIRV_DIS}" --stamp "${V1_LAYOUT_STAMP}"
        DEPENDS "${PROJECT_SOURCE_DIR}/src/tools/check_v1_layout.py"
                "${CMAKE_CURRENT_SOURCE_DIR}/include/radiante/v1/uniforms.glsl" ${GLSL_DEPENDS}
        VERBATIM
    )
    add_custom_target(check_v1_layout ALL DEPENDS "${V1_LAYOUT_STAMP}")
else()
    message(STATUS "radiante/v1 layout check skipped: it needs Python 3 and spirv-dis")
endif()

install(
    DIRECTORY ${SPIRV_OUTPUT_PATH}/
    DESTINATION ${PRISM_INSTALL_BIN_DIR}/res
    FILES_MATCHING PATTERN "*.spv"
)

install(
    DIRECTORY ${SPIRV_OUTPUT_PATH}/
    DESTINATION ${PRISM_INSTALL_LIB_DIR}/shaders
    FILES_MATCHING PATTERN "*.spv"
)

# The public headers of the shader pack interface (radiante/v1/...), installed as they are. Every pack compile searches
# this folder (shader_pack_loader.cpp), so a pack includes them instead of carrying copies of Radiante's internals.
install(
    DIRECTORY ${CMAKE_CURRENT_SOURCE_DIR}/include/
    DESTINATION ${PRISM_INSTALL_LIB_DIR}/shaders/include
)

set(ZIP_INSTALL_DEST "${PRISM_INSTALL_LIB_DIR}/shaders/world/ray_tracing")
set(RT_INTERNAL_ROOT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/world/ray_tracing/internal")
set(RT_UTIL_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/util")
set(RT_COMMON_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../common")
set(RT_SHARC_SRC_DIR "${PROJECT_SOURCE_DIR}/extern/sharc/include")
set(RT_ZIP_STAGING_DIR "${CMAKE_CURRENT_BINARY_DIR}/ray_tracing_internal_zip")
# Packs no longer built; install removes them so an old copy is not offered in the shader pack list.
set(RT_LEGACY_SHADER_PACK_ZIPS restir-di.zip advanced.zip advanced.zip.txt vanilla-pt.zip vanilla-pt.zip.txt)

foreach(RT_PACK_NAME ${PRISM_BUILT_IN_SHADER_PACKS})
    if(NOT EXISTS "${RT_INTERNAL_ROOT_DIR}/${RT_PACK_NAME}/configs.json")
        message(FATAL_ERROR "Built-in shader pack is missing configs.json: ${RT_INTERNAL_ROOT_DIR}/${RT_PACK_NAME}")
    endif()
endforeach()
set(RT_EXTENDING_PACKS_DIR "${PROJECT_SOURCE_DIR}/../examples/shaderpacks")
foreach(RT_PACK_NAME ${PRISM_BUILT_IN_EXTENDING_PACKS})
    if(NOT EXISTS "${RT_EXTENDING_PACKS_DIR}/${RT_PACK_NAME}/configs.json")
        message(FATAL_ERROR "Built-in shader pack is missing configs.json: ${RT_EXTENDING_PACKS_DIR}/${RT_PACK_NAME}")
    endif()
endforeach()
message(STATUS "Installing ray tracing built-in shader packs: ${PRISM_BUILT_IN_SHADER_PACKS} ${PRISM_BUILT_IN_EXTENDING_PACKS}")

install(CODE "
    file(MAKE_DIRECTORY \"${ZIP_INSTALL_DEST}\")
    file(REMOVE \"${ZIP_INSTALL_DEST}/internal.zip\")
    foreach(RT_LEGACY_SHADER_PACK_ZIP ${RT_LEGACY_SHADER_PACK_ZIPS})
        file(REMOVE \"${ZIP_INSTALL_DEST}/\${RT_LEGACY_SHADER_PACK_ZIP}\")
    endforeach()

    foreach(RT_PACK_NAME ${PRISM_BUILT_IN_SHADER_PACKS})
        set(RT_PACK_SRC_DIR \"${RT_INTERNAL_ROOT_DIR}/\${RT_PACK_NAME}\")
        set(RT_PACK_STAGING_DIR \"${RT_ZIP_STAGING_DIR}/\${RT_PACK_NAME}\")
        set(RT_PACK_OUTPUT \"${ZIP_INSTALL_DEST}/\${RT_PACK_NAME}.zip\")

        file(REMOVE_RECURSE \"\${RT_PACK_STAGING_DIR}\")
        file(MAKE_DIRECTORY \"\${RT_PACK_STAGING_DIR}\")
        file(COPY \"\${RT_PACK_SRC_DIR}/\" DESTINATION \"\${RT_PACK_STAGING_DIR}\")
        file(COPY \"${RT_UTIL_SRC_DIR}/\" DESTINATION \"\${RT_PACK_STAGING_DIR}/util\")
        file(COPY \"${RT_COMMON_SRC_DIR}/\" DESTINATION \"\${RT_PACK_STAGING_DIR}/common\")
        file(COPY \"${RT_SHARC_SRC_DIR}/\" DESTINATION \"\${RT_PACK_STAGING_DIR}/extern/sharc/include\")
        file(REMOVE \"\${RT_PACK_OUTPUT}\")

        execute_process(
            COMMAND \"${CMAKE_COMMAND}\" -E tar \"cf\" \"\${RT_PACK_OUTPUT}\" --format=zip .
            WORKING_DIRECTORY \"\${RT_PACK_STAGING_DIR}\"
            RESULT_VARIABLE ZIP_RESULT
            OUTPUT_VARIABLE ZIP_STDOUT
            ERROR_VARIABLE ZIP_STDERR
        )

        if(NOT ZIP_RESULT EQUAL 0)
            message(FATAL_ERROR \"Failed to create \${RT_PACK_NAME}.zip (code=\${ZIP_RESULT})\\nstdout: \${ZIP_STDOUT}\\nstderr: \${ZIP_STDERR}\")
        endif()
    endforeach()

    # Packs that extend radiante-pt are zipped as they are, without the example's README: the loader puts
    # radiante-pt under them when it loads them.
    foreach(RT_PACK_NAME ${PRISM_BUILT_IN_EXTENDING_PACKS})
        set(RT_PACK_STAGING_DIR \"${RT_ZIP_STAGING_DIR}/extending/\${RT_PACK_NAME}\")
        set(RT_PACK_OUTPUT \"${ZIP_INSTALL_DEST}/\${RT_PACK_NAME}.zip\")

        file(REMOVE_RECURSE \"\${RT_PACK_STAGING_DIR}\")
        file(MAKE_DIRECTORY \"\${RT_PACK_STAGING_DIR}\")
        file(COPY \"${RT_EXTENDING_PACKS_DIR}/\${RT_PACK_NAME}/\" DESTINATION \"\${RT_PACK_STAGING_DIR}\"
             PATTERN \"README.md\" EXCLUDE)
        file(REMOVE \"\${RT_PACK_OUTPUT}\")

        execute_process(
            COMMAND \"${CMAKE_COMMAND}\" -E tar \"cf\" \"\${RT_PACK_OUTPUT}\" --format=zip .
            WORKING_DIRECTORY \"\${RT_PACK_STAGING_DIR}\"
            RESULT_VARIABLE ZIP_RESULT
            OUTPUT_VARIABLE ZIP_STDOUT
            ERROR_VARIABLE ZIP_STDERR
        )

        if(NOT ZIP_RESULT EQUAL 0)
            message(FATAL_ERROR \"Failed to create \${RT_PACK_NAME}.zip (code=\${ZIP_RESULT})\\nstdout: \${ZIP_STDOUT}\\nstderr: \${ZIP_STDERR}\")
        endif()
    endforeach()
")
