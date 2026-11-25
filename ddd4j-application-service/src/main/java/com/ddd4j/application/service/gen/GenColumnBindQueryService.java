package com.ddd4j.application.service.gen;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.gen.dto.GenColumnBindPageQuery;
import com.ddd4j.application.service.gen.dto.GenColumnBindView;
import com.ddd4j.application.service.gen.dto.GenColumnBindViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.GenColumnBindEntity;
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
public class GenColumnBindQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final GenColumnBindViewMapStruct genColumnBindViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<ColumnScopedPageResponse> index(Long menuId, GenColumnBindPageQuery query) {
        return columnCriteriaGuard.rejectIfHidden(GenColumnBindView.class, ColumnCriteriaGuard.conditions(
                        GenColumnBindPageQuery.Fields.columnType, query.getColumnType()))
                .then(rowScopeResolver.resolve(GenColumnBindView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(GenColumnBindPageQuery.Fields.deleteStatus).is(false);
                    if (!ObjectUtils.isEmpty(query.getColumnType())) {
                        criteria = criteria.and(GenColumnBindPageQuery.Fields.columnType).like("%" + query.getColumnType() + "%");
                    }
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(GenColumnBindPageQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<GenColumnBindView>> list = r2dbcEntityTemplate.select(GenColumnBindEntity.class).matching(qry).all().collectList().map(genColumnBindViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), GenColumnBindEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, GenColumnBindPageQuery query) {
        return rowScopeResolver.resolve(GenColumnBindView.class.getCanonicalName())
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(GenColumnBindPageQuery.Fields.deleteStatus).is(true);
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(GenColumnBindPageQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<GenColumnBindView>> list = r2dbcEntityTemplate.select(GenColumnBindEntity.class).matching(qry).all().collectList().map(genColumnBindViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), GenColumnBindEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<GenColumnBindView> queryByColumnType(String columnType) {
        return r2dbcEntityTemplate.selectOne(Query.query(Criteria.where(GenColumnBindPageQuery.Fields.columnType).is(columnType)), GenColumnBindEntity.class).map(genColumnBindViewMapStruct::toView);
    }
}
