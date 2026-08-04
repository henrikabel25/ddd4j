package com.ddd4j.domain.gen;

import com.ddd4j.domain.gen.exception.ObjectNameNullException;
import com.ddd4j.domain.gen.exception.ObjectTypeNullException;
import com.ddd4j.domain.gen.exception.ValueObjectNullException;
import org.springframework.util.ObjectUtils;

public record GenAggregateValueObject(String objectName, String objectValue, Byte objectType) {

    public GenAggregateValueObject {
        if (ObjectUtils.isEmpty(objectName)) {
            throw new ObjectNameNullException();
        }
        if (ObjectUtils.isEmpty(objectValue)) {
            throw new ValueObjectNullException();
        }
        if (ObjectUtils.isEmpty(objectType)) {
            throw new ObjectTypeNullException();
        }
    }
}
