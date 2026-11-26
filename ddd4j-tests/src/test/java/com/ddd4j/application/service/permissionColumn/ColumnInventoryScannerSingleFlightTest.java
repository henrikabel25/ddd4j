package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 任务表序号 13 / D24：「刷新数据清单」单例加锁。
 * <p>验证 {@link ColumnInventoryScanner#refreshExclusive()} 的单飞行为：
 * 一轮扫描正在执行时，后来的调用直接返回手上那份基线，不启动第二轮扫描。
 * <p>「进行中」是用 mock 卡住扫描的收尾动作造出来的：{@code pushToCache} 在扫描线程里同步调用
 * {@code setCache}，那里等闩，于是 {@code refreshing} 标志一直没让出来——比线程 sleep 碰运气可靠。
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
    void concurrentCallsShouldReuseBaseline() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger writes = new AtomicInteger();
        when(redisHelper.setCache(anyString(), any(), any())).thenAnswer(invocation -> {
            writes.incrementAndGet();
            gate.await(5, TimeUnit.SECONDS);
            return Mono.empty();
        });

        Disposable inFlight = scanner.refreshExclusive().subscribe();
        long deadline = System.currentTimeMillis() + 5000;
        while (writes.get() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(1, writes.get(), "第一轮扫描已经进入收尾，此时刷新锁还没让出来");

        ScanBaseline.ScanResult reused = scanner.refreshExclusive().block();
        ScanBaseline.ScanResult reusedAgain = scanner.refreshExclusive().block();
        assertSame(reused, reusedAgain, "刷新进行中：后来的调用复用同一份当前基线实例");
        assertSame(baseline.current(), reused, "刷新进行中：返回的就是手上那份基线，不是新扫的一份");
        assertFalse(reused.isEmpty(), "复用的一份是刚扫出来的清单，不是空基线");
        assertEquals(1, writes.get(), "刷新进行中：不许启动第二轮扫描");

        gate.countDown();
        inFlight.dispose();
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
