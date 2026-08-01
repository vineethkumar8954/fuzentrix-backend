package com.fuzentrix.backend.ai.provider;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class AiJsonSchemas {

    private AiJsonSchemas() {
    }

    static ObjectNode courseChatSchema() {
        JsonNodeFactory f = JsonNodeFactory.instance;

        ObjectNode scope = f.objectNode();
        scope.put("type", "string");
        scope.putArray("enum")
                .add("COURSE")
                .add("GENERAL_CS")
                .add("REFUSAL")
                .add("INSUFFICIENT_CONTEXT");

        ObjectNode answer = f.objectNode();
        answer.put("type", "string");

        ObjectNode refusalReason = f.objectNode();
        refusalReason.put("type", "string");

        ObjectNode properties = f.objectNode();
        properties.set("scope", scope);
        properties.set("answer", answer);
        properties.set("refusalReason", refusalReason);

        ObjectNode schema = f.objectNode();
        schema.put("type", "object");
        schema.set("properties", properties);
        schema.putArray("required")
                .add("scope")
                .add("answer")
                .add("refusalReason");
        schema.put("additionalProperties", false);

        return schema;
    }
}
