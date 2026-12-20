package cn.axuu.flowkit.example.grain;

import cn.axuu.flowkit.example.grain.entity.StorageHouse;
import cn.axuu.flowkit.example.grain.mapper.StorageHouseMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 仓房演示种子数据（原 flowable-boot 迁入 biz-example）。 */
@Component
public class GrainSeedRunner implements ApplicationRunner {
    private final StorageHouseMapper houseMapper;

    public GrainSeedRunner(StorageHouseMapper houseMapper) {
        this.houseMapper = houseMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (houseMapper.selectCount(null) > 0) return;
        seed("WH-N01", "H1", new BigDecimal("5000"), "READY");
        seed("WH-E02", "H2", new BigDecimal("3000"), "READY");
        seed("WH-S03", "H3", new BigDecimal("4000"), "CLEANING");
    }

    private void seed(String wh, String code, BigDecimal cap, String status) {
        StorageHouse h = new StorageHouse();
        h.setWarehouse(wh);
        h.setHouseCode(code);
        h.setCapacityTon(cap);
        h.setStatus(status);
        h.setTempCablePlaced(0);
        houseMapper.insert(h);
    }
}
