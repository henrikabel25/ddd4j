package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.fixture.view.dto.FixtureEndpointView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("用户自建接口：绑定不依赖服务命名，也不依赖 dto 包的具体位置")
class ColumnInventoryScannerUserEndpointTest {

    private static final String FIXTURE_VIEW = FixtureEndpointView.class.getName();

    private static ScanBaseline scan() {
        ScanBaseline baseline = new ScanBaseline();
        new ColumnInventoryScanner(baseline, null).scan();
        return baseline;
    }

    @Test
    @DisplayName("控制器方法返回类型里出现 View 即绑定页面")
    void bindsControllerReturnType() {
        ScanBaseline baseline = scan();
        assertTrue(baseline.classNamesOfPage("/fixture/endpoint").contains(FIXTURE_VIEW),
                () -> "/fixture/endpoint 未绑定 " + FIXTURE_VIEW + "，页面清单=" + baseline.pagePaths());
        assertTrue(baseline.scanned(FIXTURE_VIEW).orElseThrow().pagePaths().contains("/fixture/endpoint"));
    }

    @Test
    @DisplayName("QueryService 只在方法体里用 View 时，按同模块类名兜底（dto 包换位置也能绑）")
    void bindsConventionallyBySameModuleClassName() {
        ScanBaseline baseline = scan();
        assertTrue(baseline.classNamesOfPage("/fixture/convention").contains(FIXTURE_VIEW),
                () -> "/fixture/convention 未绑定 " + FIXTURE_VIEW + "，页面清单=" + baseline.pagePaths());
    }
}
