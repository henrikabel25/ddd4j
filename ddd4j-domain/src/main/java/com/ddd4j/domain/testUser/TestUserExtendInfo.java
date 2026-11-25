package com.ddd4j.domain.testUser;
import java.math.BigDecimal;

public record TestUserExtendInfo(Boolean isVisible, BigDecimal amount, Integer sortOrder, String defaultValue, Boolean isRequired, Integer columnScale, Integer columnPrecision) {
}
