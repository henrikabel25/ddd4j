package com.ddd4j.application.service.permissionColumn.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 字段候选组装读模型（契约 C-5 / 子域 8，D12）：<b>按 (页面, 实体组)</b> 给出配置台可选字段清单。
 *
 * <h2>D12 的三级来源（本类即其服务端可见面）</h2>
 * <ol>
 *   <li>{@link #metaCandidates} 元数据候选（第一优先级）：{@code FieldLockMetadata.fieldCandidates(pageId, group)}
 *       取 {@code gen_columns} 的 {@code prop_java_entity / prop_column_comment}；元数据缺失时为空数组
 *       （实测 17 组只有 {@code testUser:testUser} 命中），前端自动降级到 ②③；</li>
 *   <li>{@link #listApis} 该组本页<b>主列表接口</b>：前端对其中每条执行一次
 *       {@code requestClient.post(api, {pageNum:1, pageSize:1})} 取响应 key 并入候选
 *       （现行「解析字段」机制，05-dev-contracts C-5 明确"继续由前端直接调"）；
 *       <b>写接口已被剔除，不再被探测</b> —— 这正是用户实测"解析字段报错"（E5/E6/V17）的根因修复点：
 *       旧口径按按钮自己的 api 嗅探，撞上 {@code create/update} 分页入参不合规就报错；</li>
 *   <li>{@link #structFields} 结构字段（D6）∪ {@link #requiredFields} 必填字段（D11）：
 *       服务端已并入 {@link #candidates}，故即使前两步都是空，候选也不至于为空集。</li>
 * </ol>
 *
 * <h2>{@link #candidates} 的口径</h2>
 * = {@code metaCandidates} ∪ {@code structFields} ∪ {@code requiredFields}（按 key 去重，保留先出现的 label）。
 * <b>不含</b>前端探测结果：探测发生在浏览器里，服务端无法代劳；前端把探测到的 key 与 {@code candidates}
 * 合并即为完整清单（顺序：candidates 在前，探测新增在后）。
 *
 * <h2>组坐标</h2>
 * {@code entityGroup} 为规范化（trim）后的组名；空白/畸形组名不会被拒绝成 501，而是按"未配组"返回空组坐标
 * （{@code ownEndpoints}/{@code candidates} 皆空数组），与运行期孤儿组 fail-open 口径一致（D3/D9）。
 */
@Data
public class FieldCandidatesView implements Serializable {

    /**
     * 页面菜单 id（menu_type=2）。
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long pageId;

    /**
     * 实体组名（规范化后，权限码前两段）。
     */
    private String entityGroup;

    /**
     * 该组在本页登记的全部接口面（D5 口径面，升序）：包含写接口，仅供配置台展示"本页该组接口"。
     */
    private List<String> ownEndpoints;

    /**
     * 该组本页可探测读接口（D12 探测目标，{@code ownEndpoints} 去掉写接口后的稳定子集，
     * <b>按探测优先级排序，前端取第 0 条探测一次即可</b>）；
     * 空数组 = 该组没有可读列表接口（如 {@code dashboard:analytics} 无后端接口），前端降级为元数据 + 手工补录。
     */
    private List<String> listApis;

    /**
     * 元数据候选（D12 第一优先级）；空数组 = 元数据缺失（降级信号，不是错误）。
     */
    private List<RuleConsoleView.FieldCandidateView> metaCandidates;

    /**
     * 必填字段（D11）：白名单缺任一即拒绝保存。
     */
    private List<String> requiredFields;

    /**
     * 锁定字段（D6 结构 ∪ D11 必填）：配置台置灰不可取消。
     */
    private List<String> lockedFields;

    /**
     * 结构字段（D6）：永不剔除；缺 {@code id} <b>不</b>拒绝保存（读侧强制保留）。
     */
    private List<String> structFields;

    /**
     * 服务端可确定的候选全集（{@code metaCandidates} ∪ {@code structFields} ∪ {@code requiredFields}，已去重）。
     */
    private List<RuleConsoleView.FieldCandidateView> candidates;
}
