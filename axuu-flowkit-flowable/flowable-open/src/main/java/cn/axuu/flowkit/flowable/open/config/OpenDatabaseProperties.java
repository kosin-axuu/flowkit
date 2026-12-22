package cn.axuu.flowkit.flowable.open.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 开放接入数据库配置属性（对齐 {@code camunda.bpm.database.*}，对应前缀 {@code flowkit.open.database.*}）。
 */
@Component
@ConfigurationProperties(prefix = "flowkit.open.database")
public class OpenDatabaseProperties {
    public static final String SCHEMA_UPDATE_TRUE = "true";
    public static final String SCHEMA_UPDATE_FALSE = "false";
    public static final String SCHEMA_UPDATE_CREATE = "create";
    public static final String SCHEMA_UPDATE_CREATE_DROP = "create-drop";
    public static final String SCHEMA_UPDATE_DROP_CREATE = "drop-create";

    public static final List<String> SCHEMA_UPDATE_VALUES = List.of(
            SCHEMA_UPDATE_TRUE,
            SCHEMA_UPDATE_FALSE,
            SCHEMA_UPDATE_CREATE,
            SCHEMA_UPDATE_CREATE_DROP,
            SCHEMA_UPDATE_DROP_CREATE
    );

    /**
     * 建表策略，合法值：{@code true} / {@code false} / {@code create} / {@code create-drop} / {@code drop-create}。
     */
    private String schemaUpdate = SCHEMA_UPDATE_TRUE;

    /**
     * 可选数据库方言（留空自动跟随引擎探测）：{@code mysql} / {@code postgres} / {@code oracle} / {@code sqlserver} / {@code h2}。
     */
    private String type = "";

    /**
     * 可选表名前缀（例如 {@code fk_} -> {@code fk_open_access_apply}）。
     */
    private String tablePrefix = "";

    /**
     * 可选数据库 Schema 名称（例如 PostgreSQL / Oracle / SQL Server / H2 的独立 Schema）。
     */
    private String schemaName = "";

    /**
     * 是否启用 JDBC 批处理写入（用于批量抄送/催办通知等；不支持批处理的代理库可设为 {@code false}）。
     */
    private boolean jdbcBatchProcessing = true;

    public String getSchemaUpdate() {
        return schemaUpdate;
    }

    public void setSchemaUpdate(String schemaUpdate) {
        if (schemaUpdate == null || schemaUpdate.isBlank()) {
            this.schemaUpdate = SCHEMA_UPDATE_TRUE;
            return;
        }
        String normalized = schemaUpdate.trim().toLowerCase(Locale.ROOT);
        if (!SCHEMA_UPDATE_VALUES.contains(normalized)) {
            throw new IllegalArgumentException("非法的 flowkit.open.database.schema-update 值: '" + schemaUpdate
                    + "'，合法值为: " + SCHEMA_UPDATE_VALUES);
        }
        this.schemaUpdate = normalized;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type == null ? "" : type.trim();
    }

    public String getTablePrefix() {
        return tablePrefix;
    }

    public void setTablePrefix(String tablePrefix) {
        this.tablePrefix = tablePrefix == null ? "" : tablePrefix.trim();
    }

    public String getSchemaName() {
        return schemaName;
    }

    public void setSchemaName(String schemaName) {
        this.schemaName = schemaName == null ? "" : schemaName.trim();
    }

    public boolean isJdbcBatchProcessing() {
        return jdbcBatchProcessing;
    }

    public void setJdbcBatchProcessing(boolean jdbcBatchProcessing) {
        this.jdbcBatchProcessing = jdbcBatchProcessing;
    }

    @Override
    public String toString() {
        return "OpenDatabaseProperties{schemaUpdate='" + schemaUpdate + "', type='" + type
                + "', tablePrefix='" + tablePrefix + "', schemaName='" + schemaName
                + "', jdbcBatchProcessing=" + jdbcBatchProcessing + '}';
    }
}
