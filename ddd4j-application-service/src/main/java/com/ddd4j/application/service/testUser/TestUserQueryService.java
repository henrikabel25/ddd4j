package com.ddd4j.application.service.testUser;

import com.ddd4j.application.service.testUser.dto.*;
import com.ddd4j.domain.util.PageResponse;
import com.ddd4j.infrastructure.persistence.entity.TestUserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TestUserQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    private final TestUserViewMapStruct mapStruct;

    public Mono<PageResponse<TestUserView>> index(TestUserPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(false);
        if (query.getColumnName() != null && !query.getColumnName().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_name").is(query.getColumnName()));
        }
        if (query.getColumnCode() != null && !query.getColumnCode().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_code").is(query.getColumnCode()));
        }
        if (query.getColumnType() != null && !query.getColumnType().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_type").is(query.getColumnType()));
        }
        if (query.getColumnLength() != null) {
            criteria = criteria.and(Criteria.where("column_length").is(query.getColumnLength()));
        }
        if (query.getColumnPrecision() != null) {
            criteria = criteria.and(Criteria.where("column_precision").is(query.getColumnPrecision()));
        }
        if (query.getColumnScale() != null) {
            criteria = criteria.and(Criteria.where("column_scale").is(query.getColumnScale()));
        }
        if (query.getIsRequired() != null) {
            criteria = criteria.and(Criteria.where("is_required").is(query.getIsRequired()));
        }
        if (query.getDefaultValue() != null && !query.getDefaultValue().isEmpty()) {
            criteria = criteria.and(Criteria.where("default_value").is(query.getDefaultValue()));
        }
        if (query.getColumnComment() != null && !query.getColumnComment().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_comment").is(query.getColumnComment()));
        }
        if (query.getSortOrder() != null) {
            criteria = criteria.and(Criteria.where("sort_order").is(query.getSortOrder()));
        }
        if (query.getIsVisible() != null) {
            criteria = criteria.and(Criteria.where("is_visible").is(query.getIsVisible()));
        }
        if (query.getAmount() != null) {
            criteria = criteria.and(Criteria.where("amount").is(query.getAmount()));
        }
        if (query.getUsername() != null && !query.getUsername().isEmpty()) {
            criteria = criteria.and(Criteria.where("username").like("%" + query.getUsername() + "%"));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<TestUserView>> list = r2dbcEntityTemplate.select(TestUserEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), TestUserEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }

    public Mono<PageResponse<TestUserView>> recycle(TestUserPageQuery query) {
        Criteria criteria = Criteria.where("delete_status").is(true);
        if (query.getColumnName() != null && !query.getColumnName().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_name").is(query.getColumnName()));
        }
        if (query.getColumnCode() != null && !query.getColumnCode().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_code").is(query.getColumnCode()));
        }
        if (query.getColumnType() != null && !query.getColumnType().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_type").is(query.getColumnType()));
        }
        if (query.getColumnLength() != null) {
            criteria = criteria.and(Criteria.where("column_length").is(query.getColumnLength()));
        }
        if (query.getColumnPrecision() != null) {
            criteria = criteria.and(Criteria.where("column_precision").is(query.getColumnPrecision()));
        }
        if (query.getColumnScale() != null) {
            criteria = criteria.and(Criteria.where("column_scale").is(query.getColumnScale()));
        }
        if (query.getIsRequired() != null) {
            criteria = criteria.and(Criteria.where("is_required").is(query.getIsRequired()));
        }
        if (query.getDefaultValue() != null && !query.getDefaultValue().isEmpty()) {
            criteria = criteria.and(Criteria.where("default_value").is(query.getDefaultValue()));
        }
        if (query.getColumnComment() != null && !query.getColumnComment().isEmpty()) {
            criteria = criteria.and(Criteria.where("column_comment").is(query.getColumnComment()));
        }
        if (query.getSortOrder() != null) {
            criteria = criteria.and(Criteria.where("sort_order").is(query.getSortOrder()));
        }
        if (query.getIsVisible() != null) {
            criteria = criteria.and(Criteria.where("is_visible").is(query.getIsVisible()));
        }
        if (query.getAmount() != null) {
            criteria = criteria.and(Criteria.where("amount").is(query.getAmount()));
        }
        if (query.getUsername() != null && !query.getUsername().isEmpty()) {
            criteria = criteria.and(Criteria.where("username").like("%" + query.getUsername() + "%"));
        }
        Query qry = Query.query(criteria)
                .limit(query.getPageSize())
                .offset((long) (query.getPageNum() - 1) * query.getPageSize());
        Mono<List<TestUserView>> list = r2dbcEntityTemplate.select(TestUserEntity.class).matching(qry).all().collectList().map(mapStruct::toViews);
        Mono<Long> count = r2dbcEntityTemplate.count(Query.query(criteria), TestUserEntity.class);
        return Mono.zip(list, count).map(tuple -> new PageResponse<>(tuple.getT1(), tuple.getT2(), query.getPageNum(), query.getPageSize()));
    }
}
