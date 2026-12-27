package com.ddd4j.infrastructure.persistence.event;

import com.ddd4j.domain.event.RecordStore;
import com.ddd4j.domain.event.SyncRecord;
import io.r2dbc.spi.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.LocalDateTime;

@Repository
@RequiredArgsConstructor
public class SyncRecordStore implements RecordStore {

    private static final String COLUMNS =
            "id, event_table, event_id, status, retry_count, last_error, note, skipped, corrected, create_time, update_time";

    private static final String APPEND = """
            insert into sync_record (event_table, event_id, status, retry_count, skipped, corrected)
            values (:eventTable, :eventId, 0, 0, 0, 0)
            """;

    private static final String FIND_OLDEST_UNCONFIRMED = "select " + COLUMNS + " from sync_record"
            + " where event_table = :eventTable and status in (0, 1, 2) order by id asc limit 1";

    private static final String FIND_PENDING_FOR_PUBLISH = "select " + COLUMNS + " from sync_record"
            + " where event_table = :eventTable"
            + " and (status = 0"
            + " or (status = 1 and update_time <= timestampadd(second, -:publishedSeconds, current_timestamp(3)))"
            + " or (status = 2 and update_time <= timestampadd(second, -:receivedSeconds, current_timestamp(3))))"
            + " order by id asc limit :limit";

    private static final String MARK_PUBLISHED = "update sync_record set status = 1,"
            + " update_time = current_timestamp(3) where id = :id and status = :expectedStatus";

    private static final String MARK_RECEIVED = "update sync_record set status = 2,"
            + " update_time = current_timestamp(3) where id = :id and status in (1, 2)";

    private static final String MARK_CONFIRMED = "update sync_record set status = 3,"
            + " update_time = current_timestamp(3) where id = :id and status in (1, 2)";

    private static final String MARK_FAILED = "update sync_record"
            + " set status = case when retry_count + 1 >= :maxRetryCount then -1 else 0 end,"
            + " retry_count = retry_count + 1,"
            + " last_error = :lastError,"
            + " update_time = current_timestamp(3)"
            + " where id = :id and status = 2";

    private static final String MARK_UPDATE_ZERO_ROWS = "update sync_record set status = -2,"
            + " last_error = :lastError, update_time = current_timestamp(3) where id = :id and status = 2";

    private static final String HAS_BLOCKED_RECORDS = "select count(*) as total from sync_record"
            + " where event_table = :eventTable and status in (-1, -2)";

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    @Override
    public Mono<Void> append(String eventTable, long eventId) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(APPEND)
                .bind("eventTable", eventTable)
                .bind("eventId", eventId)
                .fetch().rowsUpdated()
                .then();
    }

    @Override
    public Flux<SyncRecord> findOldestUnconfirmed(String eventTable) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(FIND_OLDEST_UNCONFIRMED)
                .bind("eventTable", eventTable)
                .map((row, metadata) -> mapRecord(row))
                .all();
    }

    @Override
    public Flux<SyncRecord> findPendingForPublish(String eventTable, Duration publishedTimeout,
                                                  Duration receivedTimeout, int limit) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(FIND_PENDING_FOR_PUBLISH)
                .bind("eventTable", eventTable)
                .bind("publishedSeconds", Math.max(0L, publishedTimeout.toSeconds()))
                .bind("receivedSeconds", Math.max(0L, receivedTimeout.toSeconds()))
                .bind("limit", limit)
                .map((row, metadata) -> mapRecord(row))
                .all()
                .collectList()
                .flatMapMany(Flux::fromIterable);
    }

    @Override
    public Mono<Boolean> markPublished(long recordId, int expectedStatus) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(MARK_PUBLISHED)
                .bind("id", recordId)
                .bind("expectedStatus", expectedStatus)
                .fetch().rowsUpdated()
                .map(updated -> updated > 0);
    }

    @Override
    public Mono<Boolean> markReceived(long recordId) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(MARK_RECEIVED)
                .bind("id", recordId)
                .fetch().rowsUpdated()
                .map(updated -> updated > 0);
    }

    @Override
    public Mono<Boolean> markConfirmed(long recordId) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(MARK_CONFIRMED)
                .bind("id", recordId)
                .fetch().rowsUpdated()
                .map(updated -> updated > 0);
    }

    @Override
    public Mono<Boolean> markFailed(long recordId, String lastError, int maxRetryCount) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(MARK_FAILED)
                .bind("id", recordId)
                .bind("maxRetryCount", maxRetryCount)
                .bind("lastError", lastError)
                .fetch().rowsUpdated()
                .map(updated -> updated > 0);
    }

    @Override
    public Mono<Boolean> markUpdateZeroRows(long recordId, String lastError) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(MARK_UPDATE_ZERO_ROWS)
                .bind("id", recordId)
                .bind("lastError", lastError)
                .fetch().rowsUpdated()
                .map(updated -> updated > 0);
    }

    @Override
    public Mono<Boolean> hasBlockedRecords(String eventTable) {
        return r2dbcEntityTemplate.getDatabaseClient().sql(HAS_BLOCKED_RECORDS)
                .bind("eventTable", eventTable)
                .map((row, metadata) -> countValue(row))
                .one()
                .map(count -> count > 0);
    }

    private SyncRecord mapRecord(Row row) {
        return new SyncRecord(
                row.get("id", Long.class),
                row.get("event_table", String.class),
                row.get("event_id", Long.class),
                intValue(row.get("status")),
                intValue(row.get("retry_count")),
                row.get("last_error", String.class),
                row.get("note", String.class),
                booleanValue(row.get("skipped")),
                booleanValue(row.get("corrected")),
                row.get("create_time", LocalDateTime.class),
                row.get("update_time", LocalDateTime.class));
    }

    private static long countValue(Row row) {
        Object value = row.get("total");
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static int intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof Boolean flag) {
            return flag ? 1 : 0;
        }
        return 0;
    }

    private static boolean booleanValue(Object value) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        return false;
    }
}
