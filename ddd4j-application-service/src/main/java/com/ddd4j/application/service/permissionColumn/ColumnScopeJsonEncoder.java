package com.ddd4j.application.service.permissionColumn;

import org.springframework.core.ResolvableType;
import org.springframework.http.MediaType;
import org.springframework.http.codec.json.JacksonJsonEncoder;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.MimeType;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

public class ColumnScopeJsonEncoder extends JacksonJsonEncoder {

    public ColumnScopeJsonEncoder(JsonMapper jsonMapper) {
        super(jsonMapper);
    }

    @Override
    public Map<String, Object> getEncodeHints(ResolvableType actualType, ResolvableType elementType,
            MediaType mediaType, ServerHttpRequest request, ServerHttpResponse response) {
        Map<String, Object> hints = new LinkedHashMap<>(
                super.getEncodeHints(actualType, elementType, mediaType, request, response));
        if (request != null
                && request.getAttributes().get(ColumnScope.REQUEST_ATTRIBUTE) instanceof ColumnScope scope) {
            hints.put(ColumnScope.HINT_KEY, scope);
        }
        return hints;
    }

    @Override
    protected ObjectWriter customizeWriter(ObjectWriter writer, MimeType mimeType, ResolvableType type,
            Map<String, Object> hints) {
        ObjectWriter configured = super.customizeWriter(writer, mimeType, type, hints);
        if (hints.get(ColumnScope.HINT_KEY) instanceof ColumnScope scope) {
            return configured.withAttribute(ColumnScope.JACKSON_ATTRIBUTE, scope);
        }
        return configured;
    }
}
