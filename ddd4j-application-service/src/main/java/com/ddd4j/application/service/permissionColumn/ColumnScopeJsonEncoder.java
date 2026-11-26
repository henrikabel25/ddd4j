package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import org.springframework.core.ResolvableType;
import org.springframework.http.MediaType;
import org.springframework.http.codec.json.Jackson2JsonEncoder;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.MimeType;

import java.util.LinkedHashMap;
import java.util.Map;

public class ColumnScopeJsonEncoder extends Jackson2JsonEncoder {

    public ColumnScopeJsonEncoder(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    @Override
    public Map<String, Object> getEncodeHints(ResolvableType elementType, ResolvableType actualType,
            MediaType mediaType, ServerHttpRequest request, ServerHttpResponse response) {
        Map<String, Object> hints = new LinkedHashMap<>(
                super.getEncodeHints(elementType, actualType, mediaType, request, response));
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
