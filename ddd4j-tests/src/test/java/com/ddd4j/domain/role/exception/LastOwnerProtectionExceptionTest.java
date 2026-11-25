package com.ddd4j.domain.role.exception;

import com.ddd4j.domain.DomainException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LastOwnerProtectionExceptionTest {

    @Test
    void constructorShouldWork() {
        LastOwnerProtectionException ex = new LastOwnerProtectionException();
        assertNotNull(ex.getMessage());
    }

    @Test
    void errorCodeShouldBe1207() {
        LastOwnerProtectionException ex = new LastOwnerProtectionException();
        assertEquals(1207, ex.getCode());
    }

    @Test
    void messageKeyShouldBeLastOwner() {
        LastOwnerProtectionException ex = new LastOwnerProtectionException();
        assertEquals("error.role.lastOwner", ex.getMessageKey());
    }

    @Test
    void shouldExtendDomainException() {
        LastOwnerProtectionException ex = new LastOwnerProtectionException();
        assertInstanceOf(DomainException.class, ex);
    }
}
