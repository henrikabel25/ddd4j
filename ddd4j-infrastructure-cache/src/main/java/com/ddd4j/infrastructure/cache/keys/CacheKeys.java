package com.ddd4j.infrastructure.cache.keys;

import com.ddd4j.infrastructure.cache.util.CacheDefinition;

import java.time.Duration;

public class CacheKeys {

    // USER
    public static final CacheDefinition USER_ALL = CacheDefinition.of("user:%s:*");
    public static final CacheDefinition USER_TOKEN = CacheDefinition.of("user:%s:token");
    public static final CacheDefinition USER_DETAIL = CacheDefinition.of("user:%s:detail");

    // MENU
    public static final CacheDefinition MENU_WITH_PERMISSIONS = CacheDefinition.of("user:%s:menuWithPermissions", Duration.ofDays(7));
    public static final CacheDefinition MENU_WITHOUT_PERMISSIONS = CacheDefinition.of("user:%s:menuWithoutPermissions", Duration.ofDays(7));

    // GEN
    public static final CacheDefinition GEN_FILES = CacheDefinition.of("user:%s:files", Duration.ofMinutes(3));
    public static final CacheDefinition GEN_TABLE_NAME = CacheDefinition.of("user:%s:tableName", Duration.ofMinutes(3));
}
