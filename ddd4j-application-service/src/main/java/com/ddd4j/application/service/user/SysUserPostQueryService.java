package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.user.dto.SysUserPostPageQuery;
import com.ddd4j.application.service.user.dto.SysUserPostQuery;
import com.ddd4j.application.service.user.dto.SysUserPostView;
import com.ddd4j.application.service.user.dto.SysUserPostViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.SysUserPostEntity;
import com.ddd4j.infrastructure.persistence.r2dbc.SysUserPostRepository;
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
public class SysUserPostQueryService {

    private final SysUserPostRepository sysUserPostRepository;

    private final SysUserPostViewMapStruct sysUserPostViewMapStruct;

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<List<SysUserPostView>> listByUserId(Long userId) {
        return sysUserPostRepository.findByUserIdAndDeleteStatusFalse(userId)
                .collectList()
                .map(sysUserPostViewMapStruct::toViews);
    }

    public Mono<ColumnScopedPageResponse> index(Long menuId, SysUserPostPageQuery query) {
        return columnCriteriaGuard.rejectIfHidden(SysUserPostView.class, ColumnCriteriaGuard.conditions(
                        SysUserPostQuery.Fields.userId, query.getUserId(),
                        SysUserPostQuery.Fields.postId, query.getPostId()))
                .then(rowScopeResolver.resolve(SysUserPostView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(SysUserPostQuery.Fields.deleteStatus).is(false);
                    if (!ObjectUtils.isEmpty(query.getUserId())) {
                        criteria = criteria.and(SysUserPostQuery.Fields.userId).is(query.getUserId());
                    }
                    if (!ObjectUtils.isEmpty(query.getPostId())) {
                        criteria = criteria.and(SysUserPostQuery.Fields.postId).is(query.getPostId());
                    }
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysUserPostQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysUserPostView>> list = r2dbcEntityTemplate.select(SysUserPostEntity.class).matching(qry).all().collectList().map(sysUserPostViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysUserPostEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, SysUserPostPageQuery query) {
        Criteria baseCriteria = Criteria.where(SysUserPostQuery.Fields.deleteStatus).is(true);
        return rowScopeResolver.resolve(SysUserPostView.class.getCanonicalName())
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysUserPostQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysUserPostView>> list = r2dbcEntityTemplate.select(SysUserPostEntity.class).matching(qry).all().collectList().map(sysUserPostViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysUserPostEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }
}
