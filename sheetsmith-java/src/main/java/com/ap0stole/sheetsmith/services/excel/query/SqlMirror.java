package com.ap0stole.sheetsmith.services.excel.query;

import org.duckdb.DuckDBAppender;
import org.duckdb.DuckDBConnection;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * A throwaway in-memory copy of the sheets that SQL can be run against. It is read-only in the only
 * way that matters: nothing done to it reaches the workbook. The SQL is written by a model, so the
 * database is cut off from files and the network before the first query and cannot be reconfigured.
 */
final class SqlMirror implements AutoCloseable {

    /** A cell longer than this is cut, or one {@code string_agg} would carry a whole column out. */
    static final int MAX_TEXT = 200;

    private static final int TIMEOUT_SECONDS = 20;
    private static final Pattern READ_QUERY = Pattern.compile("(?is)^\\s*(select|with)\\b.*");

    record Result(List<String> columns, List<Map<String, Object>> rows, boolean truncated) {}

    private final DuckDBConnection connection;

    private SqlMirror(DuckDBConnection connection) {
        this.connection = connection;
    }

    static SqlMirror of(List<SheetTables.Table> tables) throws SQLException {
        DuckDBConnection connection = (DuckDBConnection) DriverManager.getConnection("jdbc:duckdb:");
        SqlMirror mirror = new SqlMirror(connection);
        try {
            for (SheetTables.Table table : tables) {
                mirror.load(table);
            }
            mirror.seal();
            return mirror;
        } catch (SQLException | RuntimeException e) {
            mirror.close();
            throw e;
        }
    }

    Result query(String sql, int maxRows, int maxCells) throws SQLException {
        String query = sql == null ? "" : sql.strip().replaceAll(";+\\s*$", "");
        if (!READ_QUERY.matcher(query).matches() || query.contains(";")) {
            throw new IllegalArgumentException("Only one SELECT (or WITH ... SELECT) statement, without \";\".");
        }
        try (ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
             Statement statement = connection.createStatement()) {
            var cancel = watchdog.schedule(() -> {
                try {
                    statement.cancel();
                } catch (SQLException _) {
                    // the query finished in the meantime
                }
            }, TIMEOUT_SECONDS, TimeUnit.SECONDS);
            try (ResultSet results = statement.executeQuery(query)) {
                return read(results, maxRows, maxCells);
            } finally {
                cancel.cancel(false);
                watchdog.shutdownNow();
            }
        }
    }

    private static Result read(ResultSet results, int maxRows, int maxCells) throws SQLException {
        ResultSetMetaData meta = results.getMetaData();
        List<String> columns = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            columns.add(meta.getColumnLabel(i));
        }
        int limit = Math.max(1, Math.min(maxRows, maxCells / Math.max(1, columns.size())));
        List<Map<String, Object>> rows = new ArrayList<>();
        while (results.next()) {
            if (rows.size() == limit) {
                return new Result(columns, rows, true);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columns.size(); i++) {
                row.put(columns.get(i - 1), plain(results.getObject(i)));
            }
            rows.add(row);
        }
        return new Result(columns, rows, false);
    }

    /** A value JSON can carry and a model can read. */
    private static Object plain(Object value) {
        if (value == null || value instanceof Boolean) return value;
        if (value instanceof Number number) {
            double d = number.doubleValue();
            return value instanceof Long || value instanceof Integer ? value : QuerySupport.round(d);
        }
        String text = String.valueOf(value);
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT) + "…";
    }

    private void load(SheetTables.Table table) throws SQLException {
        StringBuilder ddl = new StringBuilder("CREATE TABLE ").append(quoted(table.name()))
                .append(" (").append(SheetTables.ROW).append(" INTEGER");
        for (SheetTables.Column column : table.columns()) {
            ddl.append(", ").append(quoted(column.name())).append(' ').append(column.type());
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute(ddl.append(')').toString());
        }
        try (DuckDBAppender appender = connection.createAppender(DuckDBConnection.DEFAULT_SCHEMA, table.name())) {
            for (int r = 0; r < table.rows().size(); r++) {
                appender.beginRow();
                appender.append(table.rowNumbers().get(r).intValue());
                Object[] values = table.rows().get(r);
                for (int c = 0; c < values.length; c++) {
                    append(appender, table.columns().get(c).type(), values[c]);
                }
                appender.endRow();
            }
        }
    }

    private static void append(DuckDBAppender appender, SheetTables.Type type, Object value) throws SQLException {
        if (value == null) {
            appender.appendNull();
            return;
        }
        switch (type) {
            case BIGINT -> appender.append(((Number) value).longValue());
            case DOUBLE -> appender.append(((Number) value).doubleValue());
            case BOOLEAN -> appender.append((boolean) (Boolean) value);
            case TIMESTAMP -> appender.append(LocalDateTime.parse((String) value));
            case VARCHAR -> appender.append(String.valueOf(value));
        }
    }

    private void seal() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET autoinstall_known_extensions = false");
            statement.execute("SET autoload_known_extensions = false");
            statement.execute("SET memory_limit = '512MB'");
            statement.execute("SET enable_external_access = false");
            statement.execute("SET lock_configuration = true");
        }
    }

    static String quoted(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
