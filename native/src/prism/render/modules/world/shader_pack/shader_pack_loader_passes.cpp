#include "prism/render/modules/world/shader_pack/shader_pack_loader_internal.hpp"

#include <algorithm>
#include <unordered_set>
#include <utility>
#include <vector>

namespace shader_pack::loader {

namespace {

using Loader = ShaderPackLoader;

Loader::ResourceList parseResources(const json &pass, std::string_view key, const std::string &context) {
    Loader::ResourceList resources;
    const json *list = field(pass, key);
    if (list == nullptr) return resources;

    const std::string listContext = at(context, key);
    if (!list->is_object()) fail(listContext + " must be an object");
    for (auto entry = list->begin(); entry != list->end(); ++entry) {
        if (entry.key() != Loader::KEY_IMAGES && entry.key() != Loader::KEY_BUFFERS) {
            fail(listContext + " only supports " + Loader::KEY_IMAGES + " and " + Loader::KEY_BUFFERS);
        }
    }
    resources.images = stringArray(*list, Loader::KEY_IMAGES, listContext);
    resources.buffers = stringArray(*list, Loader::KEY_BUFFERS, listContext);
    return resources;
}

Loader::FullScreenPassConfig parseFullScreenPass(const json &pass, const fs::path &root, const std::string &context) {
    Loader::FullScreenPassConfig config;
    config.name = requireString(pass, Loader::KEY_NAME, context);
    config.fragmentShaderPath = requireFile(pass, Loader::KEY_FRAGMENT, root, context);
    config.target = requireString(pass, Loader::KEY_TARGET, context);
    config.inputs = parseResources(pass, Loader::KEY_INPUTS, context);
    config.outputs = parseResources(pass, Loader::KEY_OUTPUTS, context);
    auto &outputImages = config.outputs.images;
    if (std::find(outputImages.begin(), outputImages.end(), config.target) == outputImages.end()) {
        outputImages.push_back(config.target);
    }

    if (const json *face = field(pass, Loader::KEY_FACE)) {
        if (!face->is_number_integer()) fail(at(context, Loader::KEY_FACE) + " must be an integer");
        const int value = face->get<int>();
        if (value < 0 || value > 5) fail(at(context, Loader::KEY_FACE) + " must be between 0 and 5");
        config.face = static_cast<uint32_t>(value);
    }
    if (const json *layer = field(pass, Loader::KEY_LAYER)) {
        if (!layer->is_number_unsigned()) fail(at(context, Loader::KEY_LAYER) + " must be an unsigned integer");
        config.layer = layer->get<uint32_t>();
    }
    if (config.face.has_value() && config.layer.has_value()) fail(context + " cannot specify both face and layer");
    config.definitions = parseDefinitions(pass, context);
    return config;
}

Loader::RenderShaderConfig parseRenderShader(const json &shader, const fs::path &root, const std::string &context) {
    if (!shader.is_object()) fail(context + " must be an object");
    Loader::RenderShaderConfig config;
    config.vertexShaderPath = requireFile(shader, Loader::KEY_VERTEX, root, context);
    config.fragmentShaderPath = requireFile(shader, Loader::KEY_FRAGMENT, root, context);
    return config;
}

Loader::RenderPassConfig parseRenderPass(const json &pass, const fs::path &root, const std::string &context) {
    Loader::RenderPassConfig config;
    config.name = requireString(pass, Loader::KEY_NAME, context);
    if (const json *shaders = field(pass, Loader::KEY_SHADER)) {
        // One vertex and fragment shader per kind of content drawn, "default" for the rest.
        const std::string shadersContext = at(context, Loader::KEY_SHADER);
        if (!shaders->is_object() || shaders->empty()) fail(shadersContext + " must be a non-empty object");
        for (auto entry = shaders->begin(); entry != shaders->end(); ++entry) {
            config.shaderConfigs.emplace(entry.key(),
                                         parseRenderShader(entry.value(), root, at(shadersContext, entry.key())));
        }
    } else {
        config.vertexShaderPath = requireFile(pass, Loader::KEY_VERTEX, root, context);
        config.fragmentShaderPath = requireFile(pass, Loader::KEY_FRAGMENT, root, context);
        config.shaderConfigs.emplace("default", Loader::RenderShaderConfig{
                                                    .vertexShaderPath = config.vertexShaderPath,
                                                    .fragmentShaderPath = config.fragmentShaderPath,
                                                });
    }
    config.content = requireString(pass, Loader::KEY_CONTENT, context);
    config.inputs = parseResources(pass, Loader::KEY_INPUTS, context);
    config.outputs = parseResources(pass, Loader::KEY_OUTPUTS, context);
    if (config.outputs.images.empty()) config.outputs.images.push_back("out:ldr");
    config.depthTest = optionalFlag(pass, Loader::KEY_DEPTH_TEST, context);
    config.depthWrite = optionalFlag(pass, Loader::KEY_DEPTH_WRITE, context);
    config.depthCompare = optionalString(pass, Loader::KEY_DEPTH_COMPARE, context);
    config.colorBlend = optionalBool(pass, Loader::KEY_COLOR_BLEND, true, context);
    config.definitions = parseDefinitions(pass, context);
    return config;
}

Loader::ComputePassConfig parseComputePass(const json &pass, const fs::path &root, const std::string &context) {
    Loader::ComputePassConfig config;
    config.name = requireString(pass, Loader::KEY_NAME, context);
    config.computeShaderPath = requireFile(pass, Loader::KEY_COMPUTE, root, context);
    config.inputs = parseResources(pass, Loader::KEY_INPUTS, context);
    config.outputs = parseResources(pass, Loader::KEY_OUTPUTS, context);
    readExpression(pass, Loader::KEY_GX, context, config.gx);
    readExpression(pass, Loader::KEY_GY, context, config.gy);
    readExpression(pass, Loader::KEY_GZ, context, config.gz);
    config.definitions = parseDefinitions(pass, context);
    return config;
}

// ---- execution scripts

std::vector<Loader::ExecutionCommand> parseCommands(const json &commands, const std::string &context);

Loader::ExecutionCommand parseCommand(const json &object, const std::string &context) {
    if (!object.is_object() || object.size() != 1) fail(context + " must be an object with exactly one command");

    using Type = Loader::ExecutionCommand::Type;
    Loader::ExecutionCommand command;
    if (const json *assign = field(object, Loader::KEY_ASSIGN)) {
        const std::string assignContext = at(context, Loader::KEY_ASSIGN);
        if (!assign->is_object() || assign->empty()) fail(assignContext + " must be a non-empty object");
        command.type = Type::Assign;
        for (auto entry = assign->begin(); entry != assign->end(); ++entry) {
            const json &value = entry.value();
            Loader::ExecutionCommand::Assignment assignment;
            if (value.is_object()) {
                const std::string entryContext = at(assignContext, entry.key());
                if (const json *type = field(value, Loader::KEY_TYPE)) {
                    if (!type->is_string()) fail(at(entryContext, Loader::KEY_TYPE) + " must be a string");
                    assignment.type = type->get<std::string>();
                    assignment.explicitType = true;
                }
                const json *assigned = field(value, Loader::KEY_VALUE);
                if (assigned == nullptr) fail(at(entryContext, Loader::KEY_VALUE) + " must be present");
                for (auto part = value.begin(); part != value.end(); ++part) {
                    if (part.key() != Loader::KEY_TYPE && part.key() != Loader::KEY_VALUE) {
                        fail(entryContext + " only supports " + Loader::KEY_TYPE + " and " + Loader::KEY_VALUE);
                    }
                }
                assignment.value = *assigned;
            } else {
                assignment.type = inferScalarType(value, false);
                assignment.value = value;
            }
            command.assignments[entry.key()] = std::move(assignment);
        }
        return command;
    }

    if (const json *pass = field(object, Loader::KEY_PASS)) {
        if (!pass->is_string()) fail(at(context, Loader::KEY_PASS) + " must be a string");
        command.type = Type::Pass;
        command.passName = pass->get<std::string>();
        return command;
    }

    const bool isIfElse = field(object, Loader::KEY_IF_ELSE) != nullptr;
    const std::string_view key = isIfElse ? Loader::KEY_IF_ELSE : Loader::KEY_WHILE;
    const json *block = field(object, key);
    if (block == nullptr) fail(context + " must contain assign, pass, if_else, or while");

    const std::string blockContext = at(context, key);
    if (!block->is_object()) fail(blockContext + " must be an object");
    command.type = isIfElse ? Type::IfElse : Type::While;
    const json *condition = field(*block, Loader::KEY_CONDITION);
    if (condition == nullptr) fail(at(blockContext, Loader::KEY_CONDITION) + " must be present");
    command.condition = *condition;
    command.thenCommands =
        parseCommands(requireArray(*block, Loader::KEY_THEN, blockContext), at(blockContext, Loader::KEY_THEN));
    if (isIfElse && field(*block, Loader::KEY_ELSE) != nullptr) {
        command.elseCommands =
            parseCommands(requireArray(*block, Loader::KEY_ELSE, blockContext), at(blockContext, Loader::KEY_ELSE));
    }
    return command;
}

std::vector<Loader::ExecutionCommand> parseCommands(const json &commands, const std::string &context) {
    if (!commands.is_array()) fail(context + " must be an array");
    std::vector<Loader::ExecutionCommand> parsed;
    parsed.reserve(commands.size());
    for (size_t i = 0; i < commands.size(); i++) parsed.push_back(parseCommand(commands[i], at(context, i)));
    return parsed;
}

std::optional<std::string> assignmentType(const Loader::ExecutionCommand::Assignment &assignment) {
    if (assignment.type.has_value()) return assignment.type;
    return inferScalarType(assignment.value, false);
}

std::string defaultValueForType(const std::string &type) {
    if (type == "bool") return "false";
    if (shader_pack::isIntType(type) || shader_pack::isEnumType(type)) return "0";
    return "0.0";
}

// Every variable the script assigns, after the globals, in the order the script first assigns it. A variable first
// assigned an expression gets its type from a later typed assignment, or stays a float.
struct VariableCollector {
    std::vector<Loader::VariableConfig> &variables;
    std::unordered_map<std::string, size_t> indices;
    std::unordered_set<std::string> untyped;

    void collect(const std::vector<Loader::ExecutionCommand> &commands) {
        for (const auto &command : commands) {
            switch (command.type) {
                case Loader::ExecutionCommand::Type::Assign:
                    for (const auto &[name, assignment] : command.assignments) add(name, assignmentType(assignment));
                    break;
                case Loader::ExecutionCommand::Type::IfElse:
                    collect(command.thenCommands);
                    collect(command.elseCommands);
                    break;
                case Loader::ExecutionCommand::Type::While: collect(command.thenCommands); break;
                case Loader::ExecutionCommand::Type::Pass: break;
            }
        }
    }

    void add(const std::string &name, const std::optional<std::string> &type) {
        const auto found = indices.find(name);
        if (found == indices.end()) {
            const std::string variableType = type.value_or("float");
            indices.emplace(name, variables.size());
            variables.push_back(
                {.name = name, .type = variableType, .defaultValue = defaultValueForType(variableType)});
            if (!type.has_value()) untyped.insert(name);
            return;
        }
        if (!type.has_value()) return;

        Loader::VariableConfig &variable = variables[found->second];
        if (untyped.erase(name) > 0) {
            variable.type = *type;
            variable.defaultValue = defaultValueForType(*type);
            return;
        }
        if (variable.type != *type) {
            fail("execution variable type mismatch for " + name + ": " + variable.type + " and " + *type);
        }
    }
};

} // namespace

Loader::PassConfig
parsePass(const json &pass, const fs::path &root, const std::string &context) {
    if (!pass.is_object()) fail(context + " must be an object");

    using Type = Loader::PassConfig::Type;
    const std::string type = requireString(pass, Loader::KEY_TYPE, context);
    Loader::PassConfig config;
    if (type == Loader::VALUE_FULL_SCREEN) {
        config.type = Type::FullScreen;
    } else if (type == Loader::VALUE_RENDER) {
        config.type = Type::Render;
    } else if (type == Loader::VALUE_RAY_TRACING) {
        fail(context + " is a ray_tracing pass, which only Radiante PT ran: Radiante no longer has it, and Radiante Flux "
                       "traces with ray queries in compute passes");
    } else if (type == Loader::VALUE_COMPUTE) {
        config.type = Type::Compute;
    } else {
        fail("unsupported pass type: " + type);
    }

    if (const json *stage = field(pass, Loader::KEY_STAGE)) {
        config.stage = parseStage(*stage, at(context, Loader::KEY_STAGE));
    } else {
        config.stage = Loader::Stage::RayTracing;
    }
    if (config.type == Type::Render && config.stage != Loader::Stage::PostRender) {
        fail("render pass must use post_render stage: " + context);
    }

    switch (config.type) {
        case Type::FullScreen: config.fullScreen = parseFullScreenPass(pass, root, context); break;
        case Type::Render: config.render = parseRenderPass(pass, root, context); break;
        case Type::Compute: config.compute = parseComputePass(pass, root, context); break;
    }
    return config;
}

const std::string &passName(const Loader::PassConfig &pass) {
    switch (pass.type) {
        case Loader::PassConfig::Type::FullScreen: return pass.fullScreen.name;
        case Loader::PassConfig::Type::Render: return pass.render.name;
        case Loader::PassConfig::Type::Compute: break;
    }
    return pass.compute.name;
}

Loader::ExecutionConfig parseExecution(const json &object, const std::string &context) {
    Loader::ExecutionConfig execution;
    if (!object.is_object()) fail(context + " must be an object");

    if (const json *globals = field(object, Loader::KEY_GLOBAL_VARIABLES)) {
        const std::string globalsContext = at(context, Loader::KEY_GLOBAL_VARIABLES);
        if (!globals->is_array()) fail(globalsContext + " must be an array");
        execution.globalVariables.reserve(globals->size());
        for (size_t i = 0; i < globals->size(); i++) {
            execution.globalVariables.push_back(parseVariable((*globals)[i], at(globalsContext, i)));
        }
    }
    if (const json *commands = field(object, Loader::KEY_COMMANDS)) {
        execution.commands = parseCommands(*commands, at(context, Loader::KEY_COMMANDS));
    }

    std::unordered_set<std::string> globalNames;
    for (const auto &variable : execution.globalVariables) {
        if (!globalNames.insert(variable.name).second) {
            fail("duplicate execution variable " + variable.name + " in " + Loader::KEY_GLOBAL_VARIABLES + " and " +
                 Loader::KEY_GLOBAL_VARIABLES);
        }
    }

    execution.variables = execution.globalVariables;
    VariableCollector collector{execution.variables};
    for (size_t i = 0; i < execution.variables.size(); i++) collector.indices[execution.variables[i].name] = i;
    collector.collect(execution.commands);
    return execution;
}

} // namespace shader_pack::loader
