package com.ddd4j.domain.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorCodeColumnPermissionTest {

    private static final Map<ErrorCode, String> NEW_CODES = Map.of(
            ErrorCode.PERMISSION_COLUMN_TARGET_CLASS_INVALID, "1972:error.permissionColumn.targetClass.invalid",
            ErrorCode.PERMISSION_COLUMN_ACTION_INVALID, "1973:error.permissionColumn.action.invalid",
            ErrorCode.PERMISSION_COLUMN_EXCLUDED_FIELD_UNKNOWN, "1974:error.permissionColumn.excludedField.unknown",
            ErrorCode.PERMISSION_COLUMN_NEW_FIELD_UNCONFIRMED, "1975:error.permissionColumn.newFieldUnconfirmed",
            ErrorCode.PERMISSION_COLUMN_STALE_RULE, "1976:error.permissionColumn.staleRule",
            ErrorCode.PERMISSION_SCOPE_TARGET_CLASS_INVALID, "1977:error.permissionScope.targetClass.invalid",
            ErrorCode.PERMISSION_COLUMN_KEY_MISSING, "1978:error.permissionColumn.key.missing");

    @Test
    void newCodesShouldUseTheAgreedNumbersAndKeys() {
        for (Map.Entry<ErrorCode, String> entry : NEW_CODES.entrySet()) {
            assertEquals(entry.getValue(), entry.getKey().getCode() + ":" + entry.getKey().getMessageKey());
        }
    }

    @Test
    void errorCodesShouldBeUnique() {
        List<Integer> codes = new ArrayList<>();
        for (ErrorCode errorCode : ErrorCode.values()) {
            codes.add(errorCode.getCode());
        }
        assertEquals(codes.stream().distinct().count(), codes.size(), "ErrorCode 里存在重复的数字码");
    }

    @Test
    void bothMessageFilesShouldCarryTheNewKeys() throws IOException {
        Properties english = load("i18n/messages.properties");
        Properties chinese = load("i18n/messages_zh_CN.properties");
        for (ErrorCode errorCode : NEW_CODES.keySet()) {
            String key = errorCode.getMessageKey();
            assertNotNull(english.getProperty(key), "messages.properties 缺键 " + key);
            assertNotNull(chinese.getProperty(key), "messages_zh_CN.properties 缺键 " + key);
            assertFalse(english.getProperty(key).isBlank(), "英文文案为空 " + key);
            assertFalse(chinese.getProperty(key).isBlank(), "中文文案为空 " + key);
        }
    }

    private Properties load(String classpathLocation) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(classpathLocation)) {
            assertNotNull(stream, "找不到 " + classpathLocation);
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        }
        return properties;
    }
}
