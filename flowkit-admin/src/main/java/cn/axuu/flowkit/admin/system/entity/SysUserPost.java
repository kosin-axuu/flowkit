package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 关联表（复合主键，无独立 id；MP 全列 insert / wrapper delete）。 */
@TableName("sys_user_post")
public class SysUserPost {
    public Long userId;
    public Long postId;

    public Long getUserId() { return userId; }
    public void setUserId(Long v) { userId = v; }
    public Long getPostId() { return postId; }
    public void setPostId(Long v) { postId = v; }
}