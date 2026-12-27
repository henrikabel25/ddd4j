package com.ddd4j.domain.datasource;

import reactor.core.publisher.Mono;
import reactor.util.context.Context;
import reactor.util.context.ContextView;

public final class DataSourceRoute {

    public static final String CONTEXT_KEY = DataSourceRoute.class.getName() + ".route";

    public static final String READ = "read";

    public static final String WRITE = "write";

    private DataSourceRoute() {
    }

    public static <T> Mono<T> read(Mono<T> source) {
        return source.contextWrite(context -> put(context, READ));
    }

    public static <T> Mono<T> write(Mono<T> source) {
        return source.contextWrite(context -> put(context, WRITE));
    }

    public static boolean isWrite(ContextView context) {
        return WRITE.equals(context.getOrDefault(CONTEXT_KEY, READ));
    }

    public static String route(ContextView context) {
        return context.getOrDefault(CONTEXT_KEY, READ);
    }

    private static Context put(Context context, String route) {
        return context.put(CONTEXT_KEY, route);
    }
}
