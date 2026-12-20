package cn.axuu.flowkit.example.leave.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import cn.axuu.flowkit.example.leave.entity.SampleLeave;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SampleLeaveMapper extends BaseMapper<SampleLeave> {
}
