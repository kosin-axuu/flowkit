package cn.axuu.flowkit.example.grain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;

@TableName("biz_storage_house")
public class StorageHouse {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String houseCode;
    public String warehouse;
    public BigDecimal capacityTon;
    public String status;
    public Integer tempCablePlaced;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getHouseCode() { return houseCode; }
    public void setHouseCode(String v) { houseCode = v; }
    public String getWarehouse() { return warehouse; }
    public void setWarehouse(String v) { warehouse = v; }
    public BigDecimal getCapacityTon() { return capacityTon; }
    public void setCapacityTon(BigDecimal v) { capacityTon = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Integer getTempCablePlaced() { return tempCablePlaced; }
    public void setTempCablePlaced(Integer v) { tempCablePlaced = v; }
}
