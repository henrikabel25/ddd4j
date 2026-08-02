package com.ddd4j.domain.gen;

import com.ddd4j.domain.AbstractDomainMask;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class GenColumnBindDomain extends AbstractDomainMask {

    private ColumnBindId bindId;

    private GenColumnBindBasicInfo basicInfo;

    public void create() {}

    public void update(GenColumnBindBasicInfo basicInfo) {
        this.basicInfo = basicInfo;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }
}
