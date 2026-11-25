package com.ddd4j.application.service.dict;

import com.ddd4j.application.service.permissionColumn.ColumnCriteriaGuard;
import com.ddd4j.application.service.permissionColumn.ColumnScopedPageResponse;
import com.ddd4j.application.service.permissionRow.RowScopeResolver;
import com.ddd4j.application.service.dict.dto.*;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.SysDictEntity;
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
public class SysDictQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final SysDictViewMapStruct sysDictViewMapStruct;

    private final SysDictItemQueryService sysDictItemQueryService;

    private final SysDictItemViewMapStruct sysDictItemViewMapStruct;

    private final RowScopeResolver rowScopeResolver;

    private final ColumnCriteriaGuard columnCriteriaGuard;


    public Mono<ColumnScopedPageResponse> index(Long menuId, SysDictPageQuery query) {
        return columnCriteriaGuard.rejectIfHidden(SysDictView.class, ColumnCriteriaGuard.conditions(
                        SysDictQuery.Fields.dictName, query.getDictName(),
                        SysDictQuery.Fields.dictCode, query.getDictCode()))
                .then(rowScopeResolver.resolve(SysDictView.class.getCanonicalName()))
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(SysDictQuery.Fields.deleteStatus).is(false);
                    if (!ObjectUtils.isEmpty(query.getDictName())) {
                        criteria = criteria.and(SysDictQuery.Fields.dictName).like("%" + query.getDictName() + "%");
                    }
                    if (!ObjectUtils.isEmpty(query.getDictCode())) {
                        criteria = criteria.and(SysDictQuery.Fields.dictCode).like("%" + query.getDictCode() + "%");
                    }
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysDictQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysDictView>> list = r2dbcEntityTemplate.select(SysDictEntity.class).matching(qry).all().collectList().map(sysDictViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysDictEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<List<SysDictView>> queryAll() {
        return r2dbcEntityTemplate.select(SysDictEntity.class).matching(Query.query(Criteria.where(SysDictQuery.Fields.deleteStatus).is(false))).all().collectList().map(sysDictViewMapStruct::toViews);
    }

    public Mono<ColumnScopedPageResponse> recycle(Long menuId, SysDictPageQuery query) {
        return rowScopeResolver.resolve(SysDictView.class.getCanonicalName())
                .flatMap(scopeResult -> {
                    Criteria criteria = Criteria.where(SysDictQuery.Fields.deleteStatus).is(true);
                    if (!scopeResult.isAll()) {
                        criteria = criteria.and(RowScopeResolver.createByInCriteria(SysDictQuery.Fields.createBy, scopeResult.getVisibleUsernames()));
                    }
                    Query qry = Query.query(criteria)
                            .limit(query.getPageSize())
                            .offset((long) (query.getPageNum() - 1) * query.getPageSize());
                    Mono<List<SysDictView>> list = r2dbcEntityTemplate.select(SysDictEntity.class).matching(qry).all().collectList().map(sysDictViewMapStruct::toViews);
                    Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), SysDictEntity.class);
                    return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
                })
                .map(ColumnScopedPageResponse::of);
    }

    public Mono<String> queryItemLabelByDictCode(String dictCode, Integer itemValue) {
        Criteria criteria = Criteria
                .where(SysDictQuery.Fields.deleteStatus).is(false)
                .and(SysDictQuery.Fields.dictCode).is(dictCode);
        Query qry = Query.query(criteria);
        return r2dbcEntityTemplate.select(SysDictEntity.class).matching(qry).one().map(sysDictViewMapStruct::toView)
                .flatMap(sysDictView -> sysDictItemQueryService.queryItemLabelByItemValueAndDictId(sysDictView.getId(), itemValue)
                        .map(SysDictItemView::getItemLabel));
    }

    public Mono<List<SysDictItemView>> queryDictByCode(String code) {
        Criteria criteria = Criteria
                .where(SysDictQuery.Fields.deleteStatus).is(false)
                .and(SysDictQuery.Fields.dictCode).is(code);
        Query qry = Query.query(criteria);
        return r2dbcEntityTemplate.select(SysDictEntity.class).matching(qry).one().map(sysDictViewMapStruct::toView)
                .flatMap(view -> sysDictItemQueryService.queryItemLabelByDictId(view.getId()));
    }

    public Mono<String> queryDictNameById(Long id) {
        if (ObjectUtils.isEmpty(id)) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysDictEntity.class)
                .matching(Query.query(Criteria
                        .where(SysDictQuery.Fields.id).is(id)
                        .and(SysDictQuery.Fields.deleteStatus).is(false)))
                .one()
                .flatMap(entity -> {
                    SysDictView view = sysDictViewMapStruct.toView(entity);
                    return view != null ? Mono.just(view.getDictCode()) : Mono.empty();
                });
    }

}
