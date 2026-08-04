package com.ddd4j.domain.dept;

import com.ddd4j.domain.dept.exception.DeptStatusNullException;
import com.ddd4j.domain.dept.exception.SortOrderNullException;
import org.springframework.util.ObjectUtils;

public record DeptExtendInfo(Integer sortOrder, Boolean deptStatus) {

    public DeptExtendInfo {
        if (ObjectUtils.isEmpty(sortOrder)) {
            throw new SortOrderNullException();
        }
        if (ObjectUtils.isEmpty(deptStatus)) {
            throw new DeptStatusNullException();
        }
    }
}
