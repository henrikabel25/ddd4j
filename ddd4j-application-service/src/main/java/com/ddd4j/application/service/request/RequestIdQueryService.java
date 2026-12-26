package com.ddd4j.application.service.request;

import com.ddd4j.application.service.request.dto.RequestIdQuery;
import com.ddd4j.application.service.request.dto.RequestIdView;
import com.ddd4j.domain.datasource.DataSourceRoute;
import com.ddd4j.domain.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RequestIdQueryService {

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    public Mono<PageResponse<RequestIdView>> index(RequestIdQuery query) {
        RequestIdQuery safeQuery = query == null ? new RequestIdQuery() : query;
        int pageNum = safeQuery.getPageNum() == null || safeQuery.getPageNum() < 1 ? 1 : safeQuery.getPageNum();
        int pageSize = safeQuery.getPageSize() == null || safeQuery.getPageSize() < 1 ? 10 : safeQuery.getPageSize();
        return DataSourceRoute.read(Mono.defer(() -> loadPage(safeQuery, pageNum, pageSize)));
    }

    private Mono<PageResponse<RequestIdView>> loadPage(RequestIdQuery query, int pageNum, int pageSize) {
        String base = """
                select t.entity_id,
                       max(case when t.sequence_no = 1 then json_unquote(json_extract(t.event_data, '$.usedApi')) end) as used_api,
                       max(case when t.sequence_no = 1 then json_unquote(json_extract(t.event_data, '$.createBy')) end) as create_by,
                       max(case when t.sequence_no = 1 then json_unquote(json_extract(t.event_data, '$.createTime')) end) as create_time,
                       max(case when t.rn = 1 then cast(json_unquote(json_extract(t.event_data, '$.repeatCount')) as unsigned) end) as repeat_count
                from (
                    select entity_id, sequence_no, event_data,
                           row_number() over (partition by entity_id order by sequence_no desc) as rn
                    from event_request
                    %s
                ) t
                group by t.entity_id
                %s
                """;
        String entityFilter = query.getRequestId() == null ? "" : "where entity_id = :requestId";
        List<String> having = new ArrayList<>();
        if (StringUtils.hasText(query.getCreateBy())) {
            having.add("locate(:createBy, create_by) > 0");
        }
        if (query.getCreateTime() != null) {
            having.add("left(create_time, 10) = :createDate");
        }
        String havingClause = having.isEmpty() ? "" : "having " + String.join(" and ", having);
        String countSql = "select count(*) as total from (" + base.formatted(entityFilter, havingClause) + ") c";
        String pageSql = base.formatted(entityFilter, havingClause)
                + " order by t.entity_id asc limit :limit offset :offset";

        DatabaseClient client = r2dbcEntityTemplate.getDatabaseClient();
        Mono<Long> countMono = bindFilters(client.sql(countSql), query).map(row -> {
            Long total = row.get("total", Long.class);
            return total == null ? 0L : total;
        }).one();
        Mono<List<RequestIdView>> rowsMono = bindFilters(client.sql(pageSql), query)
                .bind("limit", pageSize)
                .bind("offset", (long) (pageNum - 1) * pageSize)
                .map((row, metadata) -> toView(row)).all().collectList();
        return Mono.zip(countMono, rowsMono)
                .map(tuple -> new PageResponse<>(tuple.getT2(), tuple.getT1(), pageNum, pageSize));
    }

    private DatabaseClient.GenericExecuteSpec bindFilters(DatabaseClient.GenericExecuteSpec spec, RequestIdQuery query) {
        if (query.getRequestId() != null) {
            spec = spec.bind("requestId", query.getRequestId());
        }
        if (StringUtils.hasText(query.getCreateBy())) {
            spec = spec.bind("createBy", query.getCreateBy());
        }
        if (query.getCreateTime() != null) {
            spec = spec.bind("createDate", query.getCreateTime().toString());
        }
        return spec;
    }

    private RequestIdView toView(io.r2dbc.spi.Row row) {
        RequestIdView view = new RequestIdView();
        view.setRequestId(row.get("entity_id", Long.class));
        view.setUsedApi(row.get("used_api", String.class));
        Long repeatCount = row.get("repeat_count", Long.class);
        view.setRepeatCount(repeatCount == null ? 0L : repeatCount);
        view.setCreateBy(row.get("create_by", String.class));
        String createTime = row.get("create_time", String.class);
        if (StringUtils.hasText(createTime)) {
            view.setCreateTime(LocalDateTime.parse(createTime));
        }
        return view;
    }
}
