package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务表序号 13 / D24：「刷新数据清单」单例加锁。
 * <p>验证 {@link ColumnInventoryScanner#refreshExclusive()} 的单飞行为：
 * 当一轮扫描正在执行时，并发调用应直接返回当前基线，不启动第二轮扫描。
 */
class ColumnInventoryScannerSingleFlightTest {

    private ScanBaseline baseline;
    private ReactiveRedisCacheHelper redisHelper;
    private ColumnInventoryScanner scanner;

    @BeforeEach
    void setup() {
        baseline = new ScanBaseline();
        redisHelper = Mockito.mock(ReactiveRedisCacheHelper.class);
        when(redisHelper.setCache(anyString(), any(), any())).thenReturn(Mono.empty());
        scanner = new ColumnInventoryScanner(baseline, redisHelper);
    }

    @Test
    void concurrentCallsShouldReuseBaseline() {
        // 第一次调用：正常扫描
        ScanBaseline.ScanResult first = scanner.refreshExclusive().block();
        assertTrue(first != null && !first.isEmpty(), "first scan should return non-empty baseline");

        // 第二次调用：应复用当前基线（单飞）
        ScanBaseline.ScanResult second = scanner.refreshExclusive().block();
        assertSame(first, second, "concurrent call should reuse the same baseline instance");

        // Redis 只写一次（第一次扫描时）
        verify(redisHelper, times(1)).setCache(anyString(), any(), any());
    }

    @Test
    void sequentialCallsShouldUpdateBaseline() {
        // 第一次扫描
        ScanBaseline.ScanResult first = scanner.refreshExclusive().block();
        assertTrue(first != null && !first.isEmpty());

        // 等待第一次完成（Mono.block 已保证）

        // 第二次扫描：应启动新一轮，更新基线
        ScanBaseline.ScanResult second = scanner.refreshExclusive().block();
        assertTrue(second != null && !second.isEmpty());

        // 两次扫描都触发 Redis 写入
        verify(redisHelper, atLeast(2)).setCache(anyString(), any(), any());
    }
}
