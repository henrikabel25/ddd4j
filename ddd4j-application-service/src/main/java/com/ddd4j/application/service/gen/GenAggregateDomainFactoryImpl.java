package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.*;
import org.springframework.stereotype.Component;

@Component
public class GenAggregateDomainFactoryImpl implements GenAggregateDomainFactory {

    @Override
    public GenAggregateDomain newInstance(InfoId infoId, GenAggregateValueObject valueObject, GenAggregateExtendInfo extendInfo) {
        GenAggregateDomain domain = new GenAggregateDomain();
        domain.setInfoId(infoId);
        domain.setValueObject(valueObject);
        domain.setExtendInfo(extendInfo);
        domain.setDeleteStatus(false);
        return domain;
    }
}
