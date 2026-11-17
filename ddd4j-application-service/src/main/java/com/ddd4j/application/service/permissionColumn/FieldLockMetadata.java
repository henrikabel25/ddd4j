package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.persistence.entity.GenColumnsEntity;
import com.ddd4j.infrastructure.persistence.entity.GenProjectInfoEntity;
import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 字段锁定元数据（Permission 上下文支撑读模型；子域 6 必填字段元数据 + 子域 7 结构字段豁免）：
 * 给出"永不剔除 / 不可取消勾选"的字段集合。<b>只读</b>——不写库、不写缓存、不引入新表、不改 gen_* 结构。
 * 消费方：配置台据此置灰（V10/V11，Agent 6 的 ruleConsole.metaCandidates/lockedFields、Agent 9 的 UI）、
 * 读侧据此强制保留（Agent 5/7）、写侧据此拒绝清零（Agent 8）。
 *
 * <h2>三层口径</h2>
 * <ul>
 *   <li><b>D6 结构字段硬豁免</b>：{@link #STRUCT_FIELDS} 为编译期常量，任何组、任何页面都并入锁定集，
 *       不进元数据、不接受配置剔除（剔了 Dept/Menu/Post 三页的树就崩、行操作失效、乐观锁与逻辑删语义丢失）。</li>
 *   <li><b>D11 必填字段锁定</b>：领域/表单必填字段在配置台置灰必勾、保存时缺失即拒绝，
 *       把旧 D15 的"白名单缺必填 → 新增事后失败 + 提示文案"前移为保存时不变量（V11）。
 *       元数据双轨：codegen 登记的模块取 {@code gen_columns}（E9），内置页面用本类常量表兜底，
 *       常量表逐项对照领域校验（{@code SysUserDomainFactoryImpl}/{@code RoleBasicInfo}/{@code DeptBasicInfo}/
 *       {@code PostBasicInfo}/{@code PostExtendInfo}/{@code DictBasicInfo}/{@code DictExtendInfo}/
 *       {@code DictItemBasicInfo}/{@code Button}）。</li>
 *   <li><b>D12 元数据优先</b>：字段候选第一优先级是本元数据；缺失（返回空 List，不报错）时前端自动降级为
 *       "探测该组本页主列表接口 + 手工补录"。<b>候选清单只含元数据</b>，
 *       D12 的并集（候选 ∪ 探测 key ∪ 结构 ∪ 必填）由 Agent 6 在 ruleConsole 侧组装，
 *       否则"元数据缺失 = 空 List"这个降级信号会被结构字段污染。</li>
 * </ul>
 *
 * <h2>gen_columns 真实语义（本轮在测试库 test_ddd_agent_20261116 实测，非沿用文档假设）</h2>
 * 实测列名是 {@code prop_java_entity}（Java 实体属性，即 JSON key）/ {@code prop_column_name}（DB 列名）/
 * {@code prop_column_comment}（字段描述，作 label）/ {@code form_visible} tinyint / {@code form_required} tinyint /
 * {@code info_id}（= {@code gen_project_info.id}）。契约草稿里的 {@code sys_table}/{@code sys_table_column}/
 * {@code java_field}/{@code form_item}/{@code is_required='1'} 在本库<b>不存在</b>（本库无 sys_table 系列表；
 * {@code is_required} 只是被描述的<b>数据行</b>，不是判定列，照抄会写出错误 SQL）。
 * 等价判定落在 {@code form_visible = 1 AND form_required = 1}，取 {@code prop_java_entity}。
 * E9 复算：gen_columns 共 39 行（form_required=1 共 5 行、=0 共 34 行），
 * 其中 test_column 模块 3 行必填（columnName/columnType/columnCode）、test_user 模块 2 行（username/columnType）。
 * 注意 {@code form_required} 是<b>表单声明</b>而非 DB 约束：test_user 物理表 column_name/column_code 也是 NOT NULL，
 * 但元数据未标必填——Agent 6/8 需据此判断"必填锁定"覆盖不到 NOT NULL 约束那一段风险。
 *
 * <h2>组名 → 表名：显式常量映射（{@link #GROUP_TABLES}）</h2>
 * 不做任何前缀截断 / contains / 相似度猜测。原因（实测）：{@code gen:column}（Column Bind 页，
 * 权限码 {@code gen:column:bind:*}）与 {@code gen:columns}（Table 页，权限码 {@code gen:columns:*}）
 * 是两个不同字符串，任何模糊判断都会把两页的组误合并。映射不到（含空串=确认无业务表）即无元数据 → 空候选。
 * 生成器新模块（V27）不在常量表里：其组名可由登记数据 {@code gen_project_info.module_name + ':' + request_name}
 * <b>整串相等</b>还原（生成模板 sql 的 permission 拼法即 {@code ${moduleName}:${requestName}:index}），
 * 这是对生成器规则的直取，不是字符串猜测，见 {@link #moduleGroupOf(GenProjectInfoEntity)}。
 *
 * <h2>pageId 的用途与 fail-open（D9）</h2>
 * 组坐标的权威派生在 {@code EntityGroupResolver}（C-1），本类不重复其职责；pageId 用于<b>一致性核对</b>：
 * 按"权限码前两段"就地派生该页按钮的组集合，核对传入组是否属于本页，不属于只 warn（孤儿组 D3 的运维线索），
 * <b>不裁剪返回值</b>——置灰清单宁多勿少，剔除会造成漏锁 → 新增事后失败（正是 D11 要消灭的场景）。
 * 任何查询异常同样降级为"内置常量 ∪ 结构字段"或空集，本类永不向上游抛错。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FieldLockMetadata {

    /**
     * D6 结构字段豁免：硬编码常量，任何组、任何页面都不许剔除（剔了树/行操作/乐观锁就坏）。
     * 取代旧 D10"含 id 全部可配、风险自担"。
     */
    public static final Set<String> STRUCT_FIELDS = Set.of(
            "id", "parentId", "children", "hasChildren", "version", "deleteStatus");

    /**
     * 组名（权限码前两段）→ 承载该组数据的物理表。显式常量映射，实测库表名核对（本库无 sys_table/sys_table_column）。
     * 空串 = 该组确认无业务表（{@code gen:table} 列的是 information_schema 的表清单，非业务实体）。
     * 无元数据 → 空候选，由前端降级为探测 + 手工补录。
     * 本表用途：①组坐标与物理落点的权威声明（供 Agent 5/6/9 对齐口径）②与生成器登记行做表名交叉核对
     * （不一致只 warn，见 {@link #moduleInfoIds(String)}）；必填字段另有两条来源（D11 双轨）：
     * 登记模块走 gen_columns，内置组走 {@link #BUILTIN_REQUIRED_FIELDS}。
     * 覆盖实测 13 页 / 17 组中的 16 组，另加生成器下一个产物 testColumn:testColumn（V27 预置）；
     * 唯一故意不映射的是 {@code dashboard:analytics}（Analytics 页，权限码 dashboard:analytics:index，
     * 实测后端<b>没有</b>该接口、前端是静态演示数据，既无实体表也无字段可探测；映射任何表都是猜）。
     */
    private static final Map<String, String> GROUP_TABLES = Map.ofEntries(
            Map.entry("sys:user", "sys_user"),
            Map.entry("sys:userPost", "sys_user_post"),
            Map.entry("sys:role", "sys_role"),
            Map.entry("sys:dept", "sys_dept"),
            Map.entry("sys:post", "sys_post"),
            Map.entry("sys:menu", "sys_menu"),
            Map.entry("sys:dict", "sys_dict"),
            Map.entry("sys:columnPermission", "permission_column"),
            Map.entry("sys:rowPermission", "permission_row"),
            // Table Management 页（/codegen/table）的四个组：gen:table 列的是 information_schema 的表清单，无业务表
            Map.entry("gen:table", ""),
            Map.entry("gen:columns", "gen_columns"),
            Map.entry("gen:aggregate", "gen_aggregate"),
            Map.entry("gen:projectInfo", "gen_project_info"),
            // Column Bind 页（/codegen/bind）：注意与 gen:columns 是不同字符串
            Map.entry("gen:column", "gen_column_bind"),
            Map.entry("gen:template", "gen_template"),
            // 生成器产物页（/testUser/testUser）：元数据来自 gen_project_info + gen_columns
            Map.entry("testUser:testUser", "test_user"),
            Map.entry("testColumn:testColumn", "test_column"));

    /**
     * 内置页面必填常量表（D11 双轨的第二轨）：逐项对照领域校验，键为组名、值为视图/命令的 JSON 字段名。
     * 只收"缺了会被领域层拒绝"的字段，不收前端约定必填（Menu 的 path/component 校验在 {@code Menu} record 里被注释掉了、
     * name 无校验，故 sys:menu 只锁 menuType/permission——口径以代码为准，宁缺不滥，避免把可空字段误置灰）。
     * sys:dict 组同时覆盖字典与字典项（{@code sys:dict:item:*} 按前两段派生进本组，E12/C-1 实测本组恰 1 组），
     * 故必填取两实体并集，否则白名单缺 itemLabel/itemValue 会让字典项新增事后失败（正是 D11 要消灭的）。
     */
    private static final Map<String, Set<String>> BUILTIN_REQUIRED_FIELDS = Map.of(
            // Account 的 Username/Password record + SysUserDomainFactoryImpl 的 deptId + updateUser 的 deptId 校验
            "sys:user", Set.of("username", "password", "deptId"),
            // RoleBasicInfo(roleName, roleCode) + RoleExtendInfo(roleStatus)
            "sys:role", Set.of("roleName", "roleCode", "roleStatus"),
            // DeptBasicInfo(deptName)；parentId 由 STRUCT_FIELDS 覆盖
            "sys:dept", Set.of("deptName"),
            // PostBasicInfo(postCode, postName) + PostExtendInfo(sortOrder, postStatus)
            "sys:post", Set.of("postCode", "postName", "sortOrder", "postStatus"),
            // MenuExtendInfo.menuType（策略 check 处 Integer 拆箱，null 直接 NPE）+ Button.permission（record 校验）
            "sys:menu", Set.of("menuType", "permission"),
            // DictBasicInfo(dictName, dictCode) + DictExtendInfo(sortOrder, dictStatus)
            // + DictItemBasicInfo(itemLabel, itemValue) + DictItemExtendInfo(itemStatus)
            "sys:dict", Set.of("dictName", "dictCode", "sortOrder", "dictStatus",
                    "itemLabel", "itemValue", "itemStatus"));

    private final R2dbcEntityTemplate r2dbcEntityTemplate;

    /**
     * 元数据候选（D12 第一优先级）：组名 → gen_columns 的 [{key,label}]；元数据缺失返回空 List（不报错）。
     * key = {@code prop_java_entity}（JSON 字段名，与读侧剔列、配置台勾选同口径），
     * label = {@code prop_column_comment}（缺失时退到 {@code prop_column_name}）。按 gen_columns.id 升序（生成顺序）。
     * 只有生成器登记过的模块（gen_project_info）才有候选；内置页面与 gen:* 生成器自身页面返回空 → 前端降级探测。
     */
    public Mono<List<FieldCandidate>> fieldCandidates(Long pageId, String entityGroup) {
        String group = normalizeGroup(entityGroup);
        if (group == null) {
            return Mono.just(List.of());
        }
        return checkGroupOnPage(pageId, group)
                .then(moduleInfoIds(group).collectList())
                .flatMap(infoIds -> infoIds.isEmpty()
                        ? Mono.just(List.<FieldCandidate>of())
                        : Flux.fromIterable(infoIds)
                                .concatMap(this::selectColumns)
                                .map(this::toCandidate)
                                .filter(candidate -> candidate.key() != null && !candidate.key().isBlank())
                                .collectList())
                .defaultIfEmpty(List.of())
                .onErrorResume(e -> {
                    log.warn("字段候选元数据查询失败，按元数据缺失降级（D12 探测 + 手工补录）：group={}, cause={}",
                            group, e.getMessage());
                    return Mono.just(List.of());
                });
    }

    /**
     * 该组该页的必填字段（表单必填列，D11 双轨）。
     * 第一轨：gen_columns 中 form_visible=1 且 form_required=1 的 prop_java_entity（E9 实测该列有数据）；
     * 该轨非空即采用（元数据优先，D12）。第二轨：内置页面常量表 {@link #BUILTIN_REQUIRED_FIELDS} 兜底。
     * 两轨都拿不到 = 空集合（仅结构字段被锁定），调用方据此不额外置灰。
     */
    public Mono<Set<String>> requiredFields(Long pageId, String entityGroup) {
        String group = normalizeGroup(entityGroup);
        if (group == null) {
            return Mono.just(Set.of());
        }
        return checkGroupOnPage(pageId, group)
                .then(codegenRequiredFields(group))
                .map(fromMeta -> fromMeta.isEmpty() ? builtinRequired(group) : fromMeta)
                .defaultIfEmpty(builtinRequired(group))
                .onErrorResume(e -> {
                    log.warn("必填字段元数据查询失败，回退内置常量表（D11）：group={}, cause={}", group, e.getMessage());
                    return Mono.just(builtinRequired(group));
                });
    }

    /**
     * 锁定集 = 结构 ∪ 必填。配置台据此置灰，读侧据此强制保留，写侧据此拒绝清零。
     * 顺序稳定：先 {@link #STRUCT_FIELDS}（按字典序，常量集本身无序）再必填字段，便于逐页打印比对。
     */
    public Mono<Set<String>> lockedFields(Long pageId, String entityGroup) {
        return requiredFields(pageId, entityGroup)
                .map(required -> {
                    Set<String> locked = new LinkedHashSet<>(STRUCT_FIELDS.stream().sorted().toList());
                    locked.addAll(required);
                    return Collections.unmodifiableSet(locked);
                });
    }

    /**
     * 内嵌候选项：key 为 JSON 字段名，label 为中文描述（供配置台直接渲染，无需再查 i18n）。
     */
    public record FieldCandidate(String key, String label) {
    }

    // ------------------------------------------------------------------ 内部实现

    private Set<String> builtinRequired(String group) {
        Set<String> constants = BUILTIN_REQUIRED_FIELDS.get(group);
        return constants == null
                ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(constants.stream().sorted().toList()));
    }

    /**
     * 第一轨：登记模块的 gen_columns 必填（form_visible=1 且 form_required=1 且未软删）。
     */
    private Mono<Set<String>> codegenRequiredFields(String group) {
        return moduleInfoIds(group)
                .collectList()
                .flatMap(infoIds -> infoIds.isEmpty()
                        ? Mono.just(Set.<String>of())
                        : Flux.fromIterable(infoIds)
                                .concatMap(infoId -> r2dbcEntityTemplate.select(GenColumnsEntity.class)
                                        .matching(Query.query(Criteria.where("infoId").is(infoId)
                                                .and("deleteStatus").is(false)
                                                .and("formVisible").is(true)
                                                .and("formRequired").is(true)))
                                        .all())
                                .map(GenColumnsEntity::getPropJavaEntity)
                                .filter(key -> key != null && !key.isBlank())
                                .distinct()
                                .collectList()
                                .map(keys -> Collections.unmodifiableSet(
                                        new LinkedHashSet<>(keys.stream().sorted().toList()))))
                .defaultIfEmpty(Set.of());
    }

    /**
     * 组名 → 生成器登记行 id（= gen_columns.info_id）。
     * 常量表 {@link #GROUP_TABLES} 只做表名核对与文档口径；定位登记行用组名与
     * {@code module_name + ':' + request_name} 的整串相等（V27 要求生成器新模块自动生效，常量表覆盖不到）。
     */
    private Flux<Long> moduleInfoIds(String group) {
        return r2dbcEntityTemplate.select(GenProjectInfoEntity.class)
                .matching(Query.query(Criteria.where("deleteStatus").is(false)))
                .all()
                .filter(info -> group.equals(moduleGroupOf(info)))
                .doOnNext(info -> {
                    String mappedTable = GROUP_TABLES.get(group);
                    if (mappedTable != null && !mappedTable.isBlank() && !mappedTable.equals(info.getTableName())) {
                        log.warn("组 {} 的显式表映射 {} 与生成器登记的实际表 {} 不一致，按登记数据为准",
                                group, mappedTable, info.getTableName());
                    }
                })
                .map(GenProjectInfoEntity::getId);
    }

    /**
     * 生成器权限码拼法的直取还原：模板 sql 里是 {@code '${moduleName}:${requestName}:index'}，
     * 故组名（前两段）= module_name + ':' + request_name。整串拼接后比较，无截断、无 contains。
     */
    private static String moduleGroupOf(GenProjectInfoEntity info) {
        String moduleName = info.getModuleName() == null ? "" : info.getModuleName().trim();
        String requestName = info.getRequestName() == null ? "" : info.getRequestName().trim();
        return moduleName.isEmpty() || requestName.isEmpty() ? "" : moduleName + ":" + requestName;
    }

    private Flux<GenColumnsEntity> selectColumns(Long infoId) {
        return r2dbcEntityTemplate.select(GenColumnsEntity.class)
                .matching(Query.query(Criteria.where("infoId").is(infoId)
                                .and("deleteStatus").is(false))
                        .sort(Sort.by(Sort.Direction.ASC, "id")))
                .all();
    }

    private FieldCandidate toCandidate(GenColumnsEntity column) {
        String comment = column.getPropColumnComment();
        String label = comment == null || comment.isBlank() ? column.getPropColumnName() : comment;
        return new FieldCandidate(column.getPropJavaEntity(), label);
    }

    /**
     * pageId 一致性核对（只 warn，不裁剪）：就地按"权限码前两段"派生本页按钮组集合。
     * 批 2 与 {@code EntityGroupResolver}（C-1）零文件交集，故这里是临时私有副本，
     * 语义与其 {@code groupOfPermission} 逐字符一致；收敛由批 3 的 Agent 5 统一。
     */
    private Mono<Void> checkGroupOnPage(Long pageId, String group) {
        if (pageId == null) {
            return Mono.empty();
        }
        return r2dbcEntityTemplate.select(SysMenuEntity.class)
                .matching(Query.query(Criteria.where("parentId").is(pageId)
                        .and("menuType").is(3)
                        .and("deleteStatus").is(false)))
                .all()
                .map(button -> groupOfPermission(button.getPermission()))
                .filter(Objects::nonNull)
                .any(group::equals)
                .doOnNext(derived -> {
                    if (!derived) {
                        log.warn("组 {} 未出现在页面 {} 的按钮派生组集合中（孤儿组，D3），锁定集仍按元数据口径返回",
                                group, pageId);
                    }
                })
                .onErrorResume(e -> {
                    log.warn("页面归属核对失败，跳过核对：pageId={}, group={}, cause={}", pageId, group, e.getMessage());
                    return Mono.just(Boolean.TRUE);
                })
                .then();
    }

    private static String normalizeGroup(String entityGroup) {
        if (entityGroup == null) {
            return null;
        }
        String group = entityGroup.trim();
        return group.isEmpty() ? null : group;
    }

    /**
     * 权限码前两段即组名：sys:user:list → "sys:user"；gen:table:edit → "gen:table"；
     * 无权限码 / 段数不足 3 → null（不参与列权限，D3/D9 fail-open）。
     */
    private static String groupOfPermission(String permission) {
        if (permission == null) {
            return null;
        }
        String value = permission.trim();
        int first = value.indexOf(':');
        if (first <= 0 || first == value.length() - 1) {
            return null;
        }
        int second = value.indexOf(':', first + 1);
        return second < 0 ? null : value.substring(0, second);
    }
}
