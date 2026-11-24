package com.ddd4j.infrastructure.persistence.entity;

import com.ddd4j.domain.util.IdGenerate;
import lombok.Data;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

/**
 * 行范围事实表（F1 建的表，读写在任务表序号 11 接上）：坐标是 <b>(角色, 数据类)</b>。
 * <p>行权限的两件事从此分开："<b>能不能进这个页面/按钮</b>"仍留在 {@code permission_row}
 * （实测 221 行里 218 行就是这个用途），"<b>能看哪些行</b>"迁到本表，
 * 数据类取值与 {@code permission_column.target_class} 同一套字典（F2 扫描清单，非法即 1977）。
 *
 * <h3>四个范围列的语义（沿用 {@code RowScopeResolver} 现口径，不新发明）</h3>
 * <ul>
 *   <li>四列全空 = 该数据类<b>全部数据可见</b>，不是拒绝；</li>
 *   <li>本表没有该 (角色, 数据类) 的行 = 不限制（否则上线当天列表全空）；</li>
 *   <li>同一 (角色, 数据类) 多行时四列<b>取并集</b>——一行四列是"或"，多行之间也是"或"。</li>
 * </ul>
 * 逻辑删除 + 乐观锁：整组替换按 (角色, 数据类) 判版本，冲突走 1957。
 */
@Data
@Table("permission_scope")
public class PermissionScopeEntity {

    @Id
    @IdGenerate
    @Column("id")
    private Long id;

    /**
     * 授权主体：角色 id（指向 {@code sys_role.id}）。本库无外键，关系只能靠注释被下一个人找到。
     */
    @Column("role_id")
    private Long roleId;

    /**
     * 数据类全限定名，与列权限同一个字典。
     */
    @Column("target_class")
    private String targetClass;

    /**
     * 本部门：部门 id 的 JSON 数组（直属精确匹配，不含子部门）。
     */
    @Column("dept_ids")
    private String deptIds;

    /**
     * 部门以及以下：根部门 id 的 JSON 数组，运行期递归展开。
     */
    @Column("dept_tree_ids")
    private String deptTreeIds;

    /**
     * 岗位：岗位 id 的 JSON 数组（任职这些岗位的用户，不含子岗位）。
     */
    @Column("post_ids")
    private String postIds;

    /**
     * 自定义人员：用户 id 的 JSON 数组。
     */
    @Column("user_ids")
    private String userIds;

    @CreatedBy
    @Column("create_by")
    private String createBy;

    @LastModifiedBy
    @Column("update_by")
    private String updateBy;

    @CreatedDate
    @Column("create_time")
    private LocalDateTime createTime;

    @LastModifiedDate
    @Column("update_time")
    private LocalDateTime updateTime;

    @Column("delete_status")
    private Boolean deleteStatus;

    @Version
    @Column("version")
    private Integer version;
}
