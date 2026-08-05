package com.ddd4j.application.service.post;

import com.ddd4j.application.service.permissionColumn.ColumnResponseFilter;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.post.dto.SysPostPageQuery;
import com.ddd4j.application.service.post.dto.SysPostQuery;
import com.ddd4j.application.service.post.dto.SysPostView;
import com.ddd4j.application.service.post.dto.SysPostViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.domain.util.ReactiveTreeUtils;
import com.ddd4j.infrastructure.persistence.entity.SysPostEntity;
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
public class SysPostQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysPostViewMapStruct sysPostViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnResponseFilter columnResponseFilter;

    public Mono<ColumnScopedPageResponse> index(Long menuId, SysPostQuery query) {
        Criteria baseCriteria = Criteria.where(SysPostQuery.Fields.deleteStatus).is(false);
        return rowScopeResolver.resolve(menuId)
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysPostQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria);
                    Mono<List<SysPostView>> list = r2dbcEntityTemplate.select(SysPostEntity.class).matching(qry).all().collectList().map(sysPostViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysPostEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), 0, 0));
                })
                .flatMap(page -> columnResponseFilter.filterPage(menuId, "/sys/post/index", page));
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, SysPostQuery query) {
        Criteria baseCriteria = Criteria.where(SysPostQuery.Fields.deleteStatus).is(true);
        return rowScopeResolver.resolve(menuId)
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysPostQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria);
                    Mono<List<SysPostView>> list = r2dbcEntityTemplate.select(SysPostEntity.class).matching(qry).all().collectList().map(sysPostViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysPostEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), 0, 0));
                })
                .flatMap(page -> columnResponseFilter.filterPage(menuId, "/sys/post/recycle", page));
    }

    public Mono<List<SysPostView>> postTree() {
        return r2dbcEntityTemplate.select(SysPostEntity.class).matching(Query.query(Criteria.where(SysPostQuery.Fields.deleteStatus).is(false)))
                .all().collectList().map(sysPostViewMapStruct::toViews)
                .flatMap(views -> ReactiveTreeUtils.buildTree(
                        views,
                        SysPostView::getId,
                        SysPostView::getParentId,
                        SysPostView::setChildren,
                        v -> v.getParentId() == null,
                        Comparator.comparing(SysPostView::getSortOrder),
                        SysPostView::getPostStatus,
                        30,
                        SysPostView::getDeleteStatus));
    }

    public Mono<List<SysPostView>> queryAllPost() {
        return r2dbcEntityTemplate.select(SysPostEntity.class).all().collectList().map(sysPostViewMapStruct::toViews);
    }
}
