package ptit.ltm.detai11.db;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * JDBC persistence manager supporting SQLite and MySQL for fraction batches.
 */
public final class DatabaseManager {

    public enum DbEngine {
        SQLITE,
        MYSQL
    }

    public record DbConfig(
            DbEngine engine,
            Path sqlitePath,
            String mysqlHost,
            int mysqlPort,
            String mysqlDb,
            String mysqlUser,
            String mysqlPassword) {

        public DbConfig {
            Objects.requireNonNull(engine, "engine must not be null");
            if (engine == DbEngine.SQLITE && sqlitePath == null) {
                throw new IllegalArgumentException("sqlitePath must not be null for SQLITE");
            }
            if (engine == DbEngine.MYSQL) {
                if (mysqlHost == null || mysqlHost.isBlank()) {
                    throw new IllegalArgumentException("mysqlHost must not be blank");
                }
                if (mysqlPort <= 0 || mysqlPort > 65535) {
                    throw new IllegalArgumentException("mysqlPort out of range: " + mysqlPort);
                }
                if (mysqlDb == null || mysqlDb.isBlank()) {
                    throw new IllegalArgumentException("mysqlDb must not be blank");
                }
            }
        }

        public static DbConfig defaultSqlite(Path sqlitePath) {
            return new DbConfig(DbEngine.SQLITE, sqlitePath, "localhost", 3306, "ltm_detai11", "ptit", "123456");
        }

        public static DbConfig mysql(String host, int port, String db, String user, String pass) {
            return new DbConfig(DbEngine.MYSQL, null, host, port, db, user == null ? "" : user, pass == null ? "" : pass);
        }
    }

    public record FractionItem(int seqNo, int tuSo, int mauSo, boolean primeDenominator) {}

    public record BatchRecord(
            long id,
            String batchCode,
            String clientEndpoint,
            int totalCount,
            int primeCount,
            String desMode,
            String cipherHexPreview,
            String status,
            String createdAt) {}

    private record ExportFractionRow(long id, long batchId, int seqNo, int tuSo, int mauSo, boolean primeDenominator) {}

    private static final List<String> SQLITE_DDL = List.of(
            """
            CREATE TABLE IF NOT EXISTS request_batches (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                batch_code TEXT NOT NULL UNIQUE,
                client_endpoint TEXT NOT NULL,
                total_count INTEGER NOT NULL,
                prime_count INTEGER NOT NULL DEFAULT 0,
                des_mode TEXT NOT NULL,
                cipher_hex_preview TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            )""",
            """
            CREATE TABLE IF NOT EXISTS fractions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                batch_id INTEGER NOT NULL,
                seq_no INTEGER NOT NULL,
                tu_so INTEGER NOT NULL,
                mau_so INTEGER NOT NULL,
                prime_denominator INTEGER NOT NULL,
                FOREIGN KEY (batch_id) REFERENCES request_batches(id) ON DELETE CASCADE,
                UNIQUE (batch_id, seq_no)
            )""",
            "CREATE INDEX IF NOT EXISTS idx_fractions_batch_id ON fractions(batch_id)"
    );

    private static final List<String> MYSQL_DDL = List.of(
            """
            CREATE TABLE IF NOT EXISTS request_batches (
                id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                batch_code VARCHAR(64) NOT NULL UNIQUE,
                client_endpoint VARCHAR(128) NOT NULL,
                total_count INT NOT NULL,
                prime_count INT NOT NULL DEFAULT 0,
                des_mode VARCHAR(16) NOT NULL,
                cipher_hex_preview TEXT NOT NULL,
                status VARCHAR(32) NOT NULL,
                created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""",
            """
            CREATE TABLE IF NOT EXISTS fractions (
                id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                batch_id BIGINT NOT NULL,
                seq_no INT NOT NULL,
                tu_so INT NOT NULL,
                mau_so INT NOT NULL,
                prime_denominator TINYINT(1) NOT NULL,
                CONSTRAINT fk_fractions_batch FOREIGN KEY (batch_id) REFERENCES request_batches(id) ON DELETE CASCADE,
                UNIQUE KEY uk_fractions_batch_seq (batch_id, seq_no)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"""
    );

    private final DbConfig config;

    public DatabaseManager(DbConfig config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
    }

    public DbConfig getConfig() {
        return config;
    }

    public void initSchema() throws SQLException {
        if (config.engine() == DbEngine.SQLITE) {
            Path parent = config.sqlitePath().toAbsolutePath().getParent();
            if (parent != null) {
                try {
                    Files.createDirectories(parent);
                } catch (Exception e) {
                    throw new SQLException("Failed to create SQLite parent directory: " + parent, e);
                }
            }
        }
        List<String> statements = config.engine() == DbEngine.SQLITE ? SQLITE_DDL : MYSQL_DDL;
        try (Connection conn = openConnection(); Statement st = conn.createStatement()) {
            for (String ddl : statements) {
                st.execute(ddl);
            }
        }
    }

    public void testConnection() throws SQLException {
        try (Connection conn = openConnection();
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT 1")) {
            if (!rs.next()) {
                throw new SQLException("Connection probe returned empty result");
            }
        }
    }

    public long saveIncomingBatch(
            String batchCode,
            String clientEndpoint,
            List<FractionItem> items,
            String desMode,
            String cipherHexPreview) throws SQLException {
        Objects.requireNonNull(batchCode, "batchCode must not be null");
        Objects.requireNonNull(clientEndpoint, "clientEndpoint must not be null");
        Objects.requireNonNull(items, "items must not be null");
        Objects.requireNonNull(desMode, "desMode must not be null");
        Objects.requireNonNull(cipherHexPreview, "cipherHexPreview must not be null");

        String insertBatchSql = """
                INSERT INTO request_batches
                (batch_code, client_endpoint, total_count, prime_count, des_mode, cipher_hex_preview, status)
                VALUES (?, ?, ?, 0, ?, ?, 'RECEIVED')""";
        String insertFractionSql = """
                INSERT INTO fractions (batch_id, seq_no, tu_so, mau_so, prime_denominator)
                VALUES (?, ?, ?, ?, ?)""";

        try (Connection conn = openConnection()) {
            conn.setAutoCommit(false);
            try {
                long batchId;
                try (PreparedStatement ps = conn.prepareStatement(insertBatchSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, batchCode);
                    ps.setString(2, clientEndpoint);
                    ps.setInt(3, items.size());
                    ps.setString(4, desMode);
                    ps.setString(5, cipherHexPreview);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Failed to obtain generated batch id");
                        }
                        batchId = keys.getLong(1);
                    }
                }

                if (!items.isEmpty()) {
                    try (PreparedStatement ps = conn.prepareStatement(insertFractionSql)) {
                        for (FractionItem item : items) {
                            ps.setLong(1, batchId);
                            ps.setInt(2, item.seqNo());
                            ps.setInt(3, item.tuSo());
                            ps.setInt(4, item.mauSo());
                            ps.setInt(5, item.primeDenominator() ? 1 : 0);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                }

                conn.commit();
                return batchId;
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException suppressed) {
                    ex.addSuppressed(suppressed);
                }
                throw ex;
            } finally {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // Connection is about to close.
                }
            }
        }
    }

    public void updateDecryptionOutcome(String batchCode, int primeCount, String status) throws SQLException {
        Objects.requireNonNull(batchCode, "batchCode must not be null");
        Objects.requireNonNull(status, "status must not be null");
        String sql = "UPDATE request_batches SET prime_count = ?, status = ? WHERE batch_code = ?";
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, primeCount);
            ps.setString(2, status);
            ps.setString(3, batchCode);
            if (ps.executeUpdate() == 0) {
                throw new SQLException("Batch not found: " + batchCode);
            }
        }
    }

    public List<BatchRecord> listRecentBatches(int limit) throws SQLException {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be > 0");
        }
        String sql = """
                SELECT id, batch_code, client_endpoint, total_count, prime_count,
                       des_mode, cipher_hex_preview, status, created_at
                FROM request_batches
                ORDER BY id DESC
                LIMIT ?""";
        List<BatchRecord> out = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(readBatchRecord(rs));
                }
            }
        }
        return out;
    }

    public List<FractionItem> listFractionsByBatch(String batchCode) throws SQLException {
        Objects.requireNonNull(batchCode, "batchCode must not be null");
        String sql = """
                SELECT f.seq_no, f.tu_so, f.mau_so, f.prime_denominator
                FROM fractions f
                JOIN request_batches b ON f.batch_id = b.id
                WHERE b.batch_code = ?
                ORDER BY f.seq_no ASC""";
        List<FractionItem> out = new ArrayList<>();
        try (Connection conn = openConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, batchCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new FractionItem(
                            rs.getInt("seq_no"),
                            rs.getInt("tu_so"),
                            rs.getInt("mau_so"),
                            rs.getInt("prime_denominator") != 0));
                }
            }
        }
        return out;
    }

    public void exportSqlScripts(Path sqliteSqlOut, Path mysqlSqlOut) throws Exception {
        List<BatchRecord> batches = new ArrayList<>();
        List<ExportFractionRow> fractions = new ArrayList<>();

        try (Connection conn = openConnection()) {
            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery("""
                            SELECT id, batch_code, client_endpoint, total_count, prime_count,
                                   des_mode, cipher_hex_preview, status, created_at
                            FROM request_batches
                            ORDER BY id ASC""")) {
                while (rs.next()) {
                    batches.add(readBatchRecord(rs));
                }
            }
            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery("""
                            SELECT id, batch_id, seq_no, tu_so, mau_so, prime_denominator
                            FROM fractions
                            ORDER BY batch_id ASC, seq_no ASC""")) {
                while (rs.next()) {
                    fractions.add(new ExportFractionRow(
                            rs.getLong("id"),
                            rs.getLong("batch_id"),
                            rs.getInt("seq_no"),
                            rs.getInt("tu_so"),
                            rs.getInt("mau_so"),
                            rs.getInt("prime_denominator") != 0));
                }
            }
        }

        if (sqliteSqlOut != null) {
            writeScript(sqliteSqlOut, buildSqlScript(DbEngine.SQLITE, batches, fractions));
        }
        if (mysqlSqlOut != null) {
            writeScript(mysqlSqlOut, buildSqlScript(DbEngine.MYSQL, batches, fractions));
        }
    }

    private Connection openConnection() throws SQLException {
        if (config.engine() == DbEngine.SQLITE) {
            String url = "jdbc:sqlite:" + config.sqlitePath().toAbsolutePath();
            Connection conn = DriverManager.getConnection(url);
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
            }
            return conn;
        }
        String url = String.format(
                "jdbc:mysql://%s:%d/%s?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false",
                config.mysqlHost(),
                config.mysqlPort(),
                config.mysqlDb());
        return DriverManager.getConnection(url, config.mysqlUser(), config.mysqlPassword());
    }

    private static BatchRecord readBatchRecord(ResultSet rs) throws SQLException {
        return new BatchRecord(
                rs.getLong("id"),
                rs.getString("batch_code"),
                rs.getString("client_endpoint"),
                rs.getInt("total_count"),
                rs.getInt("prime_count"),
                rs.getString("des_mode"),
                rs.getString("cipher_hex_preview"),
                rs.getString("status"),
                rs.getString("created_at"));
    }

    private String buildSqlScript(
            DbEngine target,
            List<BatchRecord> batches,
            List<ExportFractionRow> fractions) {
        StringBuilder sb = new StringBuilder();
        boolean isMySql = target == DbEngine.MYSQL;
        if (isMySql) {
            String dbName = (config.mysqlDb() == null || config.mysqlDb().isBlank()) ? "ltm_detai11" : config.mysqlDb();
            sb.append("CREATE DATABASE IF NOT EXISTS ").append(dbName).append(" CHARACTER SET utf8mb4;\n");
            sb.append("USE ").append(dbName).append(";\n\n");
        } else {
            sb.append("PRAGMA foreign_keys = ON;\n\n");
        }

        for (String ddl : isMySql ? MYSQL_DDL : SQLITE_DDL) {
            sb.append(ddl).append(";\n\n");
        }

        if (!batches.isEmpty() || !fractions.isEmpty()) {
            sb.append("DELETE FROM fractions;\n");
            sb.append("DELETE FROM request_batches;\n\n");
        }

        for (BatchRecord b : batches) {
            sb.append("INSERT INTO request_batches ")
                    .append("(id, batch_code, client_endpoint, total_count, prime_count, des_mode, cipher_hex_preview, status, created_at) VALUES (")
                    .append(b.id()).append(", ")
                    .append(sqlLiteral(b.batchCode(), isMySql)).append(", ")
                    .append(sqlLiteral(b.clientEndpoint(), isMySql)).append(", ")
                    .append(b.totalCount()).append(", ")
                    .append(b.primeCount()).append(", ")
                    .append(sqlLiteral(b.desMode(), isMySql)).append(", ")
                    .append(sqlLiteral(b.cipherHexPreview(), isMySql)).append(", ")
                    .append(sqlLiteral(b.status(), isMySql)).append(", ")
                    .append(sqlLiteral(b.createdAt(), isMySql))
                    .append(");\n");
        }

        if (!batches.isEmpty() && !fractions.isEmpty()) {
            sb.append('\n');
        }

        for (ExportFractionRow f : fractions) {
            sb.append("INSERT INTO fractions ")
                    .append("(id, batch_id, seq_no, tu_so, mau_so, prime_denominator) VALUES (")
                    .append(f.id()).append(", ")
                    .append(f.batchId()).append(", ")
                    .append(f.seqNo()).append(", ")
                    .append(f.tuSo()).append(", ")
                    .append(f.mauSo()).append(", ")
                    .append(f.primeDenominator() ? 1 : 0)
                    .append(");\n");
        }

        return sb.toString();
    }

    private static String sqlLiteral(String value, boolean escapeBackslash) {
        if (value == null) {
            return "NULL";
        }
        String escaped = value;
        if (escapeBackslash) {
            escaped = escaped
                    .replace("\\", "\\\\")
                    .replace("\r", "\\r")
                    .replace("\n", "\\n")
                    .replace("\0", "\\0");
        }
        escaped = escaped.replace("'", "''");
        return "'" + escaped + "'";
    }

    private static void writeScript(Path out, String content) throws Exception {
        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(out, content, StandardCharsets.UTF_8);
    }
}
