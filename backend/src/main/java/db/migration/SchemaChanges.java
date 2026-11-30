package db.migration;

import java.sql.*;

final class SchemaChanges {
    private SchemaChanges() {}
    static void execute(Connection db, String sql) throws SQLException {
        try (Statement statement = db.createStatement()) { statement.execute(sql); }
    }
    static void column(Connection db, String table, String name, String definition) throws SQLException {
        try (ResultSet columns = db.getMetaData().getColumns(db.getCatalog(), null, table, name)) {
            if (columns.next()) return;
        }
        execute(db, "ALTER TABLE " + table + " ADD COLUMN " + name + " " + definition);
    }
    static void index(Connection db, String table, String name, String columns, boolean unique) throws SQLException {
        try (ResultSet indexes = db.getMetaData().getIndexInfo(db.getCatalog(), null, table, false, false)) {
            while (indexes.next()) if (name.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) return;
        }
        execute(db, "CREATE " + (unique ? "UNIQUE " : "") + "INDEX " + name + " ON " + table + " (" + columns + ")");
    }
    static boolean hasForeignKey(Connection db, String table, String name) throws SQLException {
        try (ResultSet keys = db.getMetaData().getImportedKeys(db.getCatalog(), null, table)) {
            while (keys.next()) if (name.equalsIgnoreCase(keys.getString("FK_NAME"))) return true;
        }
        return false;
    }
    static void foreignKey(Connection db, String table, String name, String definition) throws SQLException {
        if (!hasForeignKey(db, table, name)) execute(db, "ALTER TABLE " + table + " ADD CONSTRAINT " + name + " " + definition);
    }
}
