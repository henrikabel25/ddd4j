package com.ddd4j.domain.dict;

import com.ddd4j.domain.dict.exception.DictCodeNullException;
import com.ddd4j.domain.dict.exception.DictNameNullException;
import org.springframework.util.ObjectUtils;

public record DictBasicInfo(String dictName, String dictCode) {

    public DictBasicInfo {
        if (ObjectUtils.isEmpty(dictCode)) {
            throw new DictCodeNullException();
        }
        if (ObjectUtils.isEmpty(dictName)) {
            throw new DictNameNullException();
        }
    }
}
