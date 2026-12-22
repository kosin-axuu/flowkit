package cn.axuu.flowkit.camunda.open.store;

import cn.axuu.flowkit.camunda.open.config.OpenDatabaseProperties;
import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.ProcessEngineConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Objects;

/**
 * 开放接入数据库支持层（对齐 Camunda {@code DefaultDatasourceConfiguration} 与 {@code ProcessEngineConfigurationImpl}）：
 * <ol>
 *   <li>优先绑定当前引擎自身使用的 {@link DataSource}，避免多数据源环境下 {@code open_*} 表与引擎 {@code ACT_*} 错库；</li>
 *   <li>读取 {@link OpenDatabaseProperties}（{@code schema-update} / {@code type} / {@code table-prefix} / {@code schema-name} / {@code jdbc-batch-processing}）；</li>
 *   <li>自动识别数据库方言（MySQL / PostgreSQL / Oracle / SQL Server / H2，并兼容主流国产库），按方言分发 DDL 与跨库 SQL；</li>
 *   <li>通过标准 JDBC {@link DatabaseMetaData} 检测表与列是否存在，摆脱对 MySQL 专属 {@code information_schema} 的依赖。</li>
 * </ol>
 */
@Component
public class OpenDbSupport {
    private static final Logger log = LoggerFactory.getLogger(OpenDbSupport.class);

    public enum DbType {
        MYSQL("mysql", true),
        POSTGRES("postgres", true),
        ORACLE("oracle", false),
        SQLSERVER("sqlserver", true),
        H2("h2", true);

        private final String code;
        private final boolean idempotentScript;

        DbType(String code, boolean idempotentScript) {
            this.code = code;
            this.idempotentScript = idempotentScript;
        }

        public String code() {
            return code;
        }

        /**
         * 建表 SQL 脚本本身是否支持重复执行（如 {@code IF NOT EXISTS} / {@code IF OBJECT_ID IS NULL}）。
         */
        public boolean isIdempotentScript() {
            return idempotentScript;
        }
    }

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final OpenDatabaseProperties properties;
    private final DbType dbType;
    private final String effectiveSchema;
    private final String bareTablePrefix;

    @Autowired
    public OpenDbSupport(ProcessEngine processEngine,
                         ObjectProvider<DataSource> defaultDataSource,
                         OpenDatabaseProperties properties) {
        ProcessEngineConfiguration cfg = processEngine != null ? processEngine.getProcessEngineConfiguration() : null;
        DataSource engineDs = cfg != null ? cfg.getDataSource() : null;
        this.dataSource = Objects.requireNonNull(
                engineDs != null ? engineDs : defaultDataSource.getIfAvailable(),
                "无法解析 Camunda 引擎 DataSource");
        this.jdbc = new JdbcTemplate(this.dataSource);
        this.properties = properties != null ? properties : new OpenDatabaseProperties();
        String engineDbType = cfg != null ? cfg.getDatabaseType() : null;
        this.dbType = resolveDbType(this.properties.getType(), engineDbType, this.dataSource);
        String[] parsedPrefix = parseSchemaAndPrefix(this.properties.getSchemaName(), this.properties.getTablePrefix());
        this.effectiveSchema = parsedPrefix[0];
        this.bareTablePrefix = parsedPrefix[1];
        log.info("camunda-open 数据源已绑定引擎库，方言={}，schemaUpdate={}，schema={}，tablePrefix={}，jdbcBatchProcessing={}",
                this.dbType.code(), this.properties.getSchemaUpdate(), this.effectiveSchema,
                this.bareTablePrefix, this.properties.isJdbcBatchProcessing());
    }

    /**
     * 供独立测试直接构造（无 Spring/ProcessEngine 上下文）。
     */
    OpenDbSupport(DataSource dataSource, OpenDatabaseProperties properties) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource 不能为空");
        this.jdbc = new JdbcTemplate(this.dataSource);
        this.properties = properties != null ? properties : new OpenDatabaseProperties();
        this.dbType = resolveDbType(this.properties.getType(), null, this.dataSource);
        String[] parsedPrefix = parseSchemaAndPrefix(this.properties.getSchemaName(), this.properties.getTablePrefix());
        this.effectiveSchema = parsedPrefix[0];
        this.bareTablePrefix = parsedPrefix[1];
    }

    public DataSource dataSource() {
        return dataSource;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public OpenDatabaseProperties properties() {
        return properties;
    }

    public DbType dbType() {
        return dbType;
    }

    public boolean isJdbcBatchProcessing() {
        return properties.isJdbcBatchProcessing();
    }

    public String effectiveSchema() {
        return effectiveSchema;
    }

    public String bareTablePrefix() {
        return bareTablePrefix;
    }

    /**
     * 返回 SQL 可直接使用的完整表名（含可选 {@code schemaName.} 与 {@code tablePrefix}）。
     */
    public String table(String logicalName) {
        String unqualified = bareTablePrefix + logicalName;
        return effectiveSchema.isEmpty() ? unqualified : (effectiveSchema + "." + unqualified);
    }

    /**
     * 返回不含 Schema 前缀的物理表名（用于 JDBC {@link DatabaseMetaData} 查询）。
     */
    public String unqualifiedTable(String logicalName) {
        return bareTablePrefix + logicalName;
    }

    public String schemaScriptPath() {
        return "sql/open-schema-" + dbType.code() + ".sql";
    }

    /**
     * 自增主键列返回名（兼容 PostgreSQL / Oracle / MySQL / SQL Server / H2）。
     */
    public String[] idKeyColumns() {
        return dbType == DbType.ORACLE ? new String[]{"ID"} : new String[]{"id"};
    }

    /**
     * 生成跨库 TOP N 查询 SQL（要求 {@code selectOrderSql} 包含 {@code ORDER BY}）。
     */
    public String limitSql(String selectOrderSql, int limit) {
        int n = Math.max(1, limit);
        return switch (dbType) {
            case ORACLE -> "SELECT * FROM (" + selectOrderSql + ") fk_t WHERE ROWNUM <= " + n;
            case SQLSERVER -> selectOrderSql + " OFFSET 0 ROWS FETCH NEXT " + n + " ROWS ONLY";
            case MYSQL, POSTGRES, H2 -> selectOrderSql + " LIMIT " + n;
        };
    }

    /**
     * 生成跨库分页 SQL（要求 {@code selectOrderSql} 包含 {@code ORDER BY}）。
     */
    public String pageSql(String selectOrderSql, int offset, int size) {
        int off = Math.max(0, offset);
        int lim = Math.max(1, size);
        return switch (dbType) {
            case ORACLE -> "SELECT * FROM (SELECT fk_t.*, ROWNUM fk_rn FROM (" + selectOrderSql
                    + ") fk_t WHERE ROWNUM <= " + (off + lim) + ") WHERE fk_rn > " + off;
            case SQLSERVER -> selectOrderSql + " OFFSET " + off + " ROWS FETCH NEXT " + lim + " ROWS ONLY";
            case MYSQL, POSTGRES, H2 -> selectOrderSql + " LIMIT " + lim + " OFFSET " + off;
        };
    }

    /**
     * 跨库删表 DDL（供 {@code drop-create} / {@code create-drop} 策略使用）。
     */
    public String dropTableDdl(String logicalTable) {
        String qualified = table(logicalTable);
        return switch (dbType) {
            case ORACLE -> "DROP TABLE " + qualified;
            case SQLSERVER -> "IF OBJECT_ID(N'" + qualified + "', N'U') IS NOT NULL DROP TABLE " + qualified;
            case MYSQL, POSTGRES, H2 -> "DROP TABLE IF EXISTS " + qualified;
        };
    }

    /**
     * 使用标准 JDBC {@link DatabaseMetaData} 检测逻辑表是否存在（自动应用 {@code schemaName}、{@code tablePrefix} 与大小写规则）。
     */
    public boolean isTablePresent(String logicalTable) {
        String physical = unqualifiedTable(logicalTable);
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            String[] catalogs = catalogCandidates(conn);
            String[] schemas = schemaCandidates(conn);
            for (String catalog : catalogs) {
                for (String schema : schemas) {
                    for (String candidate : nameCandidates(physical)) {
                        try (ResultSet rs = meta.getTables(catalog, schema, candidate, new String[]{"TABLE"})) {
                            if (rs.next()) return true;
                        }
                    }
                }
            }
            return false;
        } catch (SQLException e) {
            throw new IllegalStateException("检测表存在性失败: " + table(logicalTable), e);
        }
    }

    private String[] catalogCandidates(Connection conn) {
        if (!effectiveSchema.isEmpty() && dbType == DbType.MYSQL) {
            return nameCandidates(effectiveSchema);
        }
        return new String[]{safeCatalog(conn)};
    }

    private String[] schemaCandidates(Connection conn) {
        if (!effectiveSchema.isEmpty() && dbType != DbType.MYSQL) {
            return nameCandidates(effectiveSchema);
        }
        return new String[]{safeSchema(conn)};
    }

    private String[] nameCandidates(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        String upper = name.toUpperCase(Locale.ROOT);
        if (lower.equals(upper)) return new String[]{lower};
        if (dbType == DbType.ORACLE || dbType == DbType.H2) {
            return new String[]{upper, lower};
        }
        return new String[]{lower, upper};
    }

    private static String[] parseSchemaAndPrefix(String schemaName, String tablePrefix) {
        String s = schemaName == null ? "" : schemaName.trim();
        String p = tablePrefix == null ? "" : tablePrefix.trim();
        int dot = p.lastIndexOf('.');
        if (dot >= 0) {
            if (s.isEmpty()) s = p.substring(0, dot).trim();
            p = p.substring(dot + 1).trim();
        }
        return new String[]{s, p};
    }

    private static String safeCatalog(Connection conn) {
        try {
            return conn.getCatalog();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safeSchema(Connection conn) {
        try {
            return conn.getSchema();
        } catch (Throwable ignored) {
            return null;
        }
    }

    static DbType resolveDbType(String configured, String engineDbType, DataSource ds) {
        DbType parsed = parseDbType(configured);
        if (parsed != null) return parsed;
        parsed = parseDbType(engineDbType);
        if (parsed != null) return parsed;
        String product = detectProductName(ds);
        parsed = parseDbType(product);
        if (parsed != null) return parsed;
        log.warn("未识别数据库产品名「{}」，回退使用 mysql 方言（可通过 flowkit.open.database.type 显式指定）", product);
        return DbType.MYSQL;
    }

    static DbType parseDbType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("h2") || s.contains("h2")) return DbType.H2;
        if (s.contains("postgres") || s.contains("kingbase") || s.contains("opengauss")
                || s.contains("vastbase") || s.contains("highgo") || s.contains("cockroach")) {
            return DbType.POSTGRES;
        }
        if (s.contains("oracle") || s.equals("dm") || s.contains("dm dbms") || s.contains("dameng")) {
            return DbType.ORACLE;
        }
        if (s.contains("mssql") || s.contains("sql server") || s.contains("sqlserver")) {
            return DbType.SQLSERVER;
        }
        if (s.contains("mysql") || s.contains("mariadb") || s.contains("oceanbase")
                || s.contains("tidb") || s.contains("polardb")) {
            return DbType.MYSQL;
        }
        return null;
    }

    private static String detectProductName(DataSource ds) {
        try (Connection conn = ds.getConnection()) {
            return conn.getMetaData().getDatabaseProductName();
        } catch (SQLException e) {
            throw new IllegalStateException("探测引擎数据库类型失败", e);
        }
    }
}
