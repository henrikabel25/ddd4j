package com.ddd4j.application.service.gen;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.gen.dto.GenProjectInfoPageQuery;
import com.ddd4j.application.service.gen.dto.GenProjectInfoQuery;
import com.ddd4j.application.service.gen.dto.GenProjectInfoView;
import com.ddd4j.application.service.gen.dto.GenProjectInfoViewMapStruct;
import com.ddd4j.domain.gen.exception.TableNameNullException;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.GenProjectInfoEntity;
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
public class GenProjectInfoQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final GenProjectInfoViewMapStruct genProjectInfoViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<ColumnScopedPageResponse> index(Long menuId, GenProjectInfoQuery query) {
        return columnCriteriaGuard.rejectIfHidden(GenProjectInfoView.class, ColumnCriteriaGuard.conditions(
                        GenProjectInfoPageQuery.Fields.tableName, query.getTableName()))
                .then(rowScopeResolver.resolve(GenProjectInfoView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(GenProjectInfoPageQuery.Fields.deleteStatus).is(false);
                    if (!ObjectUtils.isEmpty(query.getTableName())) {
                        criteria = criteria.and(GenProjectInfoPageQuery.Fields.tableName).is(query.getTableName());
                    }
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(GenProjectInfoPageQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(Integer.MAX_VALUE)
                            .offset(0);
                    Mono<List<GenProjectInfoView>> list = r2dbcEntityTemplate.select(GenProjectInfoEntity.class).matching(qry).all().collectList().map(genProjectInfoViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), GenProjectInfoEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), 0, 0));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<GenProjectInfoView> queryGenInfoByTableName(String tableName) {

        if (ObjectUtils.isEmpty(tableName)) {
            throw new TableNameNullException();
        }

        Criteria criteria = Criteria
                .where(GenProjectInfoQuery.Fields.deleteStatus).is(false)
                .and(GenProjectInfoQuery.Fields.tableName).is(tableName);
        Query qry = Query.query(criteria);
        return r2dbcEntityTemplate.select(GenProjectInfoEntity.class).matching(qry).one().map(genProjectInfoViewMapStruct::toView);
    }
}
