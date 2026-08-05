package com.ddd4j.application.service.dept;

import com.ddd4j.application.service.permissionColumn.ColumnResponseFilter;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.dept.dto.SysDeptQuery;
import com.ddd4j.application.service.dept.dto.SysDeptView;
import com.ddd4j.application.service.dept.dto.SysDeptViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import com.ddd4j.infrastructure.persistence.entity.SysDeptEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SysDeptQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysDeptViewMapStruct sysDeptViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnResponseFilter columnResponseFilter;

    public Mono<ColumnScopedPageResponse> index(Long menuId, SysDeptQuery query) {
        Criteria baseCriteria = Criteria.where(SysDeptQuery.Fields.deleteStatus).is(false);
        return rowScopeResolver.resolve(menuId)
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysDeptQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria);
                    Mono<List<SysDeptView>> list = r2dbcEntityTemplate.select(SysDeptEntity.class).matching(qry).all().collectList().map(sysDeptViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysDeptEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), 0, 0));
                })
                .flatMap(page -> columnResponseFilter.filterPage(menuId, "/sys/dept/index", page));
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, SysDeptQuery query) {
        Criteria baseCriteria = Criteria.where(SysDeptQuery.Fields.deleteStatus).is(true);
        return rowScopeResolver.resolve(menuId)
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysDeptQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria);
                    Mono<List<SysDeptView>> list = r2dbcEntityTemplate.select(SysDeptEntity.class).matching(qry).all().collectList().map(sysDeptViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysDeptEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), 0, 0));
                })
                .flatMap(page -> columnResponseFilter.filterPage(menuId, "/sys/dept/recycle", page));
    }

    public Mono<List<SysDeptView>> deptTree() {
        return r2dbcEntityTemplate.select(SysDeptEntity.class).matching(Query.query(Criteria.where(SysDeptQuery.Fields.deleteStatus).is(false)))
                .all().collectList().map(sysDeptViewMapStruct::toViews)
                .flatMap(views -> ReactiveTreeUtils.buildTree(
                        views,
                        SysDeptView::getId,
                        SysDeptView::getParentId,
                        SysDeptView::setChildren,
                        v -> v.getParentId() == null,
                        Comparator.comparing(SysDeptView::getSortOrder),
                        SysDeptView::getDeptStatus,
                        30,
                        SysDeptView::getDeleteStatus));
    }
    public Mono<List<SysDeptView>> queryAllDept() {
        return r2dbcEntityTemplate.select(SysDeptEntity.class).all().collectList().map(sysDeptViewMapStruct::toViews);
    }
}
