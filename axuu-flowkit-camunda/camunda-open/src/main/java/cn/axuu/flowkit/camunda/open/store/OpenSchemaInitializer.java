package cn.axuu.flowkit.camunda.open.store;

import cn.axuu.flowkit.camunda.open.config.OpenDatabaseProperties;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 启动时在当前引擎库初始化开放接入所需的 12 张轻量表（7 张运行核心表 + 5 张引擎自治组织/权限表，无需依赖 admin）。
 * <p>
 * 对齐 Camunda {@code SchemaOperationsProcessEngineBuild} + {@code DbSqlSession#dbSchemaUpdate}，
 * 通过 {@code flowkit.open.database.schema-update} 控制 5 种策略：
 * <ul>
 *   <li>{@code true}（默认）：检测表存在性，缺失时自动执行方言脚本建表；</li>
 *   <li>{@code false}：不执行任何 DDL，表缺失时输出对应方言手工脚本路径；</li>
 *   <li>{@code create}：直接执行建表脚本；</li>
 *   <li>{@code create-drop}：启动时建表，应用优雅关闭（{@code @PreDestroy}）时删表；</li>
 *   <li>{@code drop-create}：启动时先删表再重建。</li>
 * </ul>
 */
@Component
public class OpenSchemaInitializer {
    private static final Logger log = LoggerFactory.getLogger(OpenSchemaInitializer.class);

    public static final List<String> OPEN_TABLES = List.of(
            "open_access_apply", "open_app_grant", "open_api_audit",
            "open_idempotency", "open_biz_instance", "open_sign_task",
            "open_cc_record",
            "open_org_dept", "open_org_user", "open_org_role",
            "open_org_user_role", "open_org_role_dept"
    );

    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile(
            "\\b(" + String.join("|", OPEN_TABLES) + ")\\b");
    private static final Pattern INDEX_PREFIX_PATTERN = Pattern.compile("\\b(uk_open_|idx_open_)");

    private final OpenDbSupport db;

    @Autowired
    public OpenSchemaInitializer(OpenDbSupport db) {
        this.db = db;
    }

    @PostConstruct
    public void init() {
        String mode = db.properties().getSchemaUpdate();
        String scriptPath = db.schemaScriptPath();

        if (OpenDatabaseProperties.SCHEMA_UPDATE_DROP_CREATE.equals(mode)) {
            dropTables();
            executeCreateScript(scriptPath);
            return;
        }

        if (OpenDatabaseProperties.SCHEMA_UPDATE_CREATE.equals(mode)
                || OpenDatabaseProperties.SCHEMA_UPDATE_CREATE_DROP.equals(mode)) {
            executeCreateScript(scriptPath);
            return;
        }

        List<String> missing = OPEN_TABLES.stream().filter(t -> !db.isTablePresent(t)).toList();

        if (OpenDatabaseProperties.SCHEMA_UPDATE_FALSE.equals(mode)) {
            if (missing.isEmpty()) {
                log.info("flowkit.open.database.schema-update=false，跳过自动建表（全部 {} 张 open_* 表已就绪，方言：{}）", OPEN_TABLES.size(), db.dbType().code());
            } else {
                log.warn("flowkit.open.database.schema-update=false，跳过自动建表；检测到缺失表 {}，请复制并手动执行 classpath:{}", missing, scriptPath);
            }
            return;
        }

        // mode == "true"
        if (!missing.isEmpty()) {
            if (missing.size() == OPEN_TABLES.size() || db.dbType().isIdempotentScript()) {
                executeCreateScript(scriptPath);
            } else {
                log.warn("方言 [{}] 检测到部分 open_* 表缺失 {}（已有部分表存在，跳过整脚本重放以避免冲突），请对照 classpath:{} 补建缺失表",
                        db.dbType().code(), missing, scriptPath);
            }
        }
    }

    @PreDestroy
    public void destroy() {
        if (OpenDatabaseProperties.SCHEMA_UPDATE_CREATE_DROP.equals(db.properties().getSchemaUpdate())) {
            log.info("flowkit.open.database.schema-update=create-drop，应用关闭时清理开放接入 open_* 表");
            dropTables();
        }
    }

    public void dropTables() {
        for (int i = OPEN_TABLES.size() - 1; i >= 0; i--) {
            String logicalTable = OPEN_TABLES.get(i);
            try {
                db.jdbc().execute(db.dropTableDdl(logicalTable));
            } catch (Exception e) {
                log.warn("忽略删表异常（可能表不存在）: {} - {}", db.table(logicalTable), e.getMessage());
            }
        }
        log.info("已执行开放接入 open_* 删表操作（方言：{}，schema：{}，tablePrefix：{}）",
                db.dbType().code(), db.effectiveSchema(), db.bareTablePrefix());
    }

    private void executeCreateScript(String scriptPath) {
        Resource script = prepareSchemaResource(scriptPath);
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.addScript(script);
        populator.execute(db.dataSource());
        log.info("已按方言 [{}] 自动初始化开放接入 open_* 表结构（classpath:{}，schema：{}，tablePrefix：{}）",
                db.dbType().code(), scriptPath, db.effectiveSchema(), db.bareTablePrefix());
    }

    private Resource prepareSchemaResource(String scriptPath) {
        ClassPathResource raw = new ClassPathResource(scriptPath);
        String schema = db.effectiveSchema();
        String prefix = db.bareTablePrefix();
        if (schema.isEmpty() && prefix.isEmpty()) {
            return raw;
        }
        try {
            String sql = raw.getContentAsString(StandardCharsets.UTF_8);
            if (!prefix.isEmpty() && prefix.matches("[A-Za-z0-9_]+")) {
                sql = INDEX_PREFIX_PATTERN.matcher(sql).replaceAll(Matcher.quoteReplacement(prefix) + "$1");
            }
            if (!schema.isEmpty() && db.dbType() == OpenDbSupport.DbType.ORACLE) {
                sql = sql.replaceAll("(?i)CREATE\\s+INDEX\\s+([A-Za-z0-9_]+)\\s+ON\\s+",
                        "CREATE INDEX " + Matcher.quoteReplacement(schema) + ".$1 ON ");
            }
            Matcher m = TABLE_NAME_PATTERN.matcher(sql);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                m.appendReplacement(sb, Matcher.quoteReplacement(db.table(m.group(1))));
            }
            m.appendTail(sb);
            return new ByteArrayResource(sb.toString().getBytes(StandardCharsets.UTF_8), scriptPath);
        } catch (IOException e) {
            throw new IllegalStateException("读取开放接入建表脚本失败: " + scriptPath, e);
        }
    }
}
