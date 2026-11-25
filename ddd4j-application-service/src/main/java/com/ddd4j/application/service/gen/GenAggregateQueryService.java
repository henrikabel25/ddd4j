package com.ddd4j.application.service.gen;


import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.gen.dto.GenAggregatePageQuery;
import com.ddd4j.application.service.gen.dto.GenAggregateQuery;
import com.ddd4j.application.service.gen.dto.GenAggregateView;
import com.ddd4j.application.service.gen.dto.GenAggregateViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.GenAggregateEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GenAggregateQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final GenAggregateViewMapStruct aggregateViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<ColumnScopedPageResponse> index(Long menuId, GenAggregatePageQuery query) {
        if (ObjectUtils.isEmpty(query.getInfoId())) {
            return Mono.empty();
        }
        return columnCriteriaGuard.rejectIfHidden(GenAggregateView.class, ColumnCriteriaGuard.conditions(
                        GenAggregateQuery.Fields.infoId, query.getInfoId()))
                .then(rowScopeResolver.resolve(GenAggregateView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(GenAggregateQuery.Fields.deleteStatus).is(false)
                            .and(GenAggregateQuery.Fields.infoId).is(query.getInfoId());
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(GenAggregateQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());

                    Mono<List<GenAggregateView>> list = r2dbcEntityTemplate.select(GenAggregateEntity.class).matching(qry).all().collectList().map(aggregateViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), GenAggregateEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<List<GenAggregateView>> queryAggregateByInfoId(Long infoId) {
        Criteria criteria = Criteria.where(GenAggregateQuery.Fields.infoId).is(infoId);
        return r2dbcEntityTemplate.select(GenAggregateEntity.class).matching(Query.query(criteria)).all().collectList().map(aggregateViewMapStruct::toViews);
    }
}
