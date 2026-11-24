package com.ddd4j.spikes.columnscope;

import org.reactivestreams.Publisher;
import org.springframework.core.ResolvableType;
import org.springframework.http.MediaType;
import org.springframework.http.ReactiveHttpOutputMessage;
import org.springframework.http.codec.EncoderHttpMessageWriter;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 备用路线：自定义写手在订阅时读 Reactor 上下文，把作用域折进编码 hints。
 * 定稿走的是编码器直接从请求属性取作用域那条更短的路，这里保留是为了证明备选方案同样可行。
 */
class ColumnScopeSpikeWriter extends EncoderHttpMessageWriter<Object> {

    static final AtomicBoolean WRITE_INVOKED = new AtomicBoolean();
    static final AtomicBoolean SCOPE_SEEN_FROM_CONTEXT = new AtomicBoolean();

    ColumnScopeSpikeWriter(ColumnScopeSpikeEncoder encoder) {
        super(encoder);
    }

    @Override
    public Mono<Void> write(Publisher<?> body, ResolvableType bodyType, MediaType mediaType,
            ReactiveHttpOutputMessage outputMessage, Map<String, Object> hints) {
        WRITE_INVOKED.set(true);
        return Mono.deferContextual(
                context -> super.write(body, bodyType, mediaType, outputMessage, withScope(hints, context)));
    }

    @Override
    public Mono<Void> write(Publisher<?> body, ResolvableType bodyType, ResolvableType elementType,
            MediaType mediaType, ServerHttpRequest request, ServerHttpResponse response,
            Map<String, Object> hints) {
        WRITE_INVOKED.set(true);
        return Mono.deferContextual(context -> super.write(body, bodyType, elementType, mediaType, request,
                response, withScope(hints, context)));
    }

    private static Map<String, Object> withScope(Map<String, Object> hints, ContextView context) {
        ColumnScopeSpike spike = context.getOrDefault(ColumnScopeSpike.CONTEXT_KEY, null);
        if (spike == null) {
            return hints;
        }
        SCOPE_SEEN_FROM_CONTEXT.set(true);
        Map<String, Object> merged = hints == null ? new HashMap<>() : new HashMap<>(hints);
        merged.put(ColumnScopeSpike.HINT_KEY, spike);
        return merged;
    }
}
