package com.ddd4j.spikes.columnscope;

import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.ResolvableType;
import org.springframework.http.MediaType;
import org.springframework.http.codec.json.Jackson2JsonEncoder;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.util.MimeType;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 打样定稿的落地点：把"本请求的列权限作用域"交给 Jackson。
 * 官方编码器留了两个口子，实测都通：getEncodeHints 能拿到当前请求（含 exchange 属性），
 * customizeWriter 能把 hints 里的东西变成 ObjectWriter 属性，后者在序列化时可读。
 */
class ColumnScopeSpikeEncoder extends Jackson2JsonEncoder {

    static final AtomicBoolean SCOPE_FOUND_IN_REQUEST_ATTRIBUTES = new AtomicBoolean();
    static final AtomicBoolean ENCODER_INVOKED = new AtomicBoolean();
    static final AtomicBoolean SCOPE_REACHED_JACKSON = new AtomicBoolean();

    ColumnScopeSpikeEncoder(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    @Override
    public Map<String, Object> getEncodeHints(ResolvableType elementType, ResolvableType actualType,
            MediaType mediaType, ServerHttpRequest request, ServerHttpResponse response) {
        Map<String, Object> hints = new LinkedHashMap<>(
                super.getEncodeHints(elementType, actualType, mediaType, request, response));
        if (request != null
                && request.getAttributes().get(ColumnScopeSpike.CONTEXT_KEY) instanceof ColumnScopeSpike spike) {
            SCOPE_FOUND_IN_REQUEST_ATTRIBUTES.set(true);
            hints.put(ColumnScopeSpike.HINT_KEY, spike);
        }
        return hints;
    }

    @Override
    protected ObjectWriter customizeWriter(ObjectWriter writer, MimeType mimeType, ResolvableType type,
            Map<String, Object> hints) {
        ENCODER_INVOKED.set(true);
        if (hints.get(ColumnScopeSpike.HINT_KEY) instanceof ColumnScopeSpike spike) {
            SCOPE_REACHED_JACKSON.set(true);
            return super.customizeWriter(writer, mimeType, type, hints)
                    .withAttribute(ColumnScopeSpike.ATTRIBUTE_KEY, spike);
        }
        return super.customizeWriter(writer, mimeType, type, hints);
    }
}
