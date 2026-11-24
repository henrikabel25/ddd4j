package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.PermissionColumnRuleEntity;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * 版本戳用例（D15 的口径面）：整组替换的并发拦截全靠它，所以"换了行"必须留痕——
 * 即便行数、行版本、更新时间三项都没变（同秒内的撤销+新建），也不能让后一次提交看起来无害。
 */
class RuleVersionStampTest {

    @Test
    void emptyGroupShouldHaveItsOwnStamp() {
        assertEquals("0:0:0:0", RuleVersionStamp.of(List.of()));
    }

    @Test
    void replacedRowShouldChangeStampEvenInTheSameSecond() {
        LocalDateTime same = LocalDateTime.of(2026, 11, 24, 10, 0, 0);
        PermissionColumnRuleEntity before = row(100L, 0, same);
        PermissionColumnRuleEntity after = row(200L, 0, same);

        assertNotEquals(RuleVersionStamp.of(List.of(before)), RuleVersionStamp.of(List.of(after)),
                "同一秒里把这一行换成另一行，戳值必须变（否则后一次整组替换会漏判成没冲突）");
    }

    @Test
    void updatedRowShouldChangeStampThroughVersion() {
        LocalDateTime same = LocalDateTime.of(2026, 11, 24, 10, 0, 0);
        PermissionColumnRuleEntity stale = row(100L, 0, same);
        PermissionColumnRuleEntity edited = row(100L, 1, same);

        assertNotEquals(RuleVersionStamp.of(List.of(stale)), RuleVersionStamp.of(List.of(edited)));
    }

    @Test
    void sameRowsShouldGiveTheSameStampRegardlessOfOrder() {
        LocalDateTime t1 = LocalDateTime.of(2026, 11, 24, 10, 0, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 11, 24, 10, 3, 0);

        assertEquals(RuleVersionStamp.of(List.of(row(7L, 1, t1), row(9L, 2, t2))),
                RuleVersionStamp.of(List.of(row(9L, 2, t2), row(7L, 1, t1))));
    }

    private PermissionColumnRuleEntity row(Long id, Integer version, LocalDateTime updateTime) {
        PermissionColumnRuleEntity entity = new PermissionColumnRuleEntity();
        entity.setId(id);
        entity.setVersion(version);
        entity.setUpdateTime(updateTime);
        return entity;
    }
}
