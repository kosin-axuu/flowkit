package cn.axuu.flowkit.admin.model.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import cn.axuu.flowkit.admin.model.entity.BpmModel;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BpmModelMapper extends BaseMapper<BpmModel> {
    /** 清理已被逻辑删除（deleted=1）但仍占着 uk_engine_key 唯一索引的旧模型记录，避免删后重建/重新导入报 Duplicate entry。 */
    @Delete("DELETE FROM bpm_model WHERE engine = #{engine} AND tenant_id = #{tenantId} AND `key` = #{key} AND deleted = 1")
    int purgeDeletedByKey(@Param("engine") String engine, @Param("tenantId") String tenantId, @Param("key") String key);
}