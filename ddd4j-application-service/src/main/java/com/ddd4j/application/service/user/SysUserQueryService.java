package com.ddd4j.application.service.user;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.user.dto.SysUserPageQuery;
import com.ddd4j.application.service.user.dto.SysUserQuery;
import com.ddd4j.application.service.user.dto.SysUserView;
import com.ddd4j.application.service.user.dto.SysUserViewMapStruct;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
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
public class SysUserQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysUserViewMapStruct sysUserViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<ColumnScopedPageResponse> index(Long menuId, SysUserPageQuery query) {
        Criteria baseCriteria = buildIndexBaseCriteria(query);
        // 被屏蔽字段当查询条件要报错，不许静默丢条件（F4 / v1 #7 / A3）；这一句在第一次碰库之前。
        return columnCriteriaGuard.rejectIfHidden(SysUserView.class, ColumnCriteriaGuard.conditions(
                        SysUserQuery.Fields.username, query.getUsername(),
                        SysUserQuery.Fields.phone, query.getPhone()))
                .then(rowScopeResolver.resolve(SysUserView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysUserQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysUserView>> list = r2dbcEntityTemplate.select(SysUserEntity.class).matching(qry).all().collectList().map(sysUserViewMapStruct::toViewList);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysUserEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    private Criteria buildIndexBaseCriteria(SysUserPageQuery query) {
        Criteria baseCriteria = Criteria.where(SysUserPageQuery.Fields.deleteStatus).is(false);
        if (!ObjectUtils.isEmpty(query.getUsername())) {
            baseCriteria = baseCriteria.and(SysUserQuery.Fields.username).like("%" + query.getUsername() + "%");
        }
        if (!ObjectUtils.isEmpty(query.getPhone())) {
            baseCriteria = baseCriteria.and(SysUserQuery.Fields.phone).like("%" + query.getPhone() + "%");
        }
        return baseCriteria;
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, SysUserPageQuery query) {
        Criteria baseCriteria = Criteria.where(SysUserPageQuery.Fields.deleteStatus).is(true);
        return rowScopeResolver.resolve(SysUserView.class.getCanonicalName())
                .flatMap(scopeResult -> {
                    Criteria criteria = baseCriteria;
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysUserQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysUserView>> list = r2dbcEntityTemplate.select(SysUserEntity.class).matching(qry).all().collectList().map(sysUserViewMapStruct::toViewList);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysUserEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<SysUserView> queryUserByUsername(String username) {
        return r2dbcEntityTemplate.selectOne(Query.query(
                Criteria.where(SysUserQuery.Fields.username)
                        .is(username).and(SysUserQuery.Fields.deleteStatus).is(false)), SysUserEntity.class)
                .map(sysUserViewMapStruct::toView);
    }

    public Mono<List<SysUserView>> queryAllUsers() {
        return r2dbcEntityTemplate.select(SysUserEntity.class)
                .matching(Query.query(Criteria.where(SysUserQuery.Fields.deleteStatus).is(false)))
                .all()
                .collectList()
                .map(sysUserViewMapStruct::toViewList);
    }
}
