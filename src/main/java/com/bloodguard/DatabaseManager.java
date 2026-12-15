
package com.bloodguard;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class DatabaseManager implements AutoCloseable {

    private static final int SCHEMA_VERSION = 2;
    private static final int MAX_BACKUPS = 14;

    private static final String MIGRATION_KEY =
            "legacy_config_permissions_migrated";

    private static final DateTimeFormatter BACKUP_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final JavaPlugin plugin;
    private final Path databasePath;

    private Connection connection;

    public DatabaseManager(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin);

        this.databasePath = plugin.getDataFolder()
                .toPath()
                .resolve("data.db");
    }

    public synchronized void initialize(
            YamlConfiguration legacyConfig
    ) throws SQLException, IOException {

        Files.createDirectories(plugin.getDataFolder().toPath());

        boolean existingDatabase =
                Files.exists(databasePath)
                        && Files.size(databasePath) > 0;

        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException exception) {
            throw new SQLException(
                    "SQLite JDBC driver is missing from the plugin JAR.",
                    exception
            );
        }

        connection = DriverManager.getConnection(
                "jdbc:sqlite:" + databasePath.toAbsolutePath()
        );

        try {
            configureDatabase();

            int currentVersion = getSchemaVersion();

            if (currentVersion > SCHEMA_VERSION) {
                throw new SQLException(
                        "Database version is newer than this plugin supports."
                );
            }

            if (existingDatabase && currentVersion < SCHEMA_VERSION) {
                createBackup();
            }

            createSchema();
            setSchemaVersion(SCHEMA_VERSION);
            migrateLegacyConfig(legacyConfig);

            plugin.getLogger().info(
                    "SQLite database initialized successfully."
            );

        } catch (SQLException | IOException | RuntimeException exception) {
            try {
                close();
            } catch (SQLException closeException) {
                exception.addSuppressed(closeException);
            }

            throw exception;
        }
    }

    private void configureDatabase() throws SQLException {

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA synchronous = FULL");
        }
    }

    private int getSchemaVersion() throws SQLException {

        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "PRAGMA user_version"
             )) {

            return result.next() ? result.getInt(1) : 0;
        }
    }

    private void setSchemaVersion(int version) throws SQLException {

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version = " + version);
        }
    }

    private void createSchema() throws SQLException {

        try (Statement statement = connection.createStatement()) {

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS rank_permissions (
                        rank TEXT NOT NULL COLLATE NOCASE,
                        permission TEXT NOT NULL COLLATE NOCASE,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        created_by TEXT NOT NULL DEFAULT 'unknown',
                        PRIMARY KEY (rank, permission)
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS rank_commands (
                        rank TEXT NOT NULL COLLATE NOCASE,
                        command TEXT NOT NULL COLLATE NOCASE,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        created_by TEXT NOT NULL DEFAULT 'unknown',
                        PRIMARY KEY (rank, command)
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS database_meta (
                        meta_key TEXT PRIMARY KEY,
                        meta_value TEXT NOT NULL
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS audit_log (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        action TEXT NOT NULL,
                        rank TEXT NOT NULL,
                        permission TEXT NOT NULL,
                        actor TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS command_audit_log (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        action TEXT NOT NULL,
                        rank TEXT NOT NULL,
                        command TEXT NOT NULL,
                        actor TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_audit_rank
                    ON audit_log(rank)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_audit_created
                    ON audit_log(created_at)
                    """);

            statement.execute("""
                    CREATE INDEX IF NOT EXISTS idx_command_audit_rank
                    ON command_audit_log(rank)
                    """);
        }
    }

    private void createBackup() throws SQLException, IOException {

        Path backupPath = backupNow();

        plugin.getLogger().info(
                "Database backup created: " + backupPath.getFileName()
        );
    }

    public synchronized Path backupNow()
            throws SQLException, IOException {

        ensureOpen();

        if (!connection.getAutoCommit()) {
            throw new SQLException(
                    "Cannot create backup during an active transaction."
            );
        }

        Path backupDirectory = databasePath.getParent()
                .resolve("backups");

        Files.createDirectories(backupDirectory);

        String timestamp = LocalDateTime.now().format(BACKUP_FORMAT);

        Path backupPath = backupDirectory.resolve(
                "data-" + timestamp + ".db"
        ).toAbsolutePath();

        if (Files.exists(backupPath)) {
            throw new IOException(
                    "Backup file already exists: " + backupPath
            );
        }

        String escapedPath = backupPath.toString()
                .replace("'", "''");

        try (Statement statement = connection.createStatement()) {
            statement.execute(
                    "VACUUM INTO '" + escapedPath + "'"
            );
        }

        if (!Files.exists(backupPath) || Files.size(backupPath) <= 0) {
            throw new IOException(
                    "Database backup verification failed."
            );
        }

        plugin.getLogger().info(
                "Database backup completed: " + backupPath.getFileName()
        );

        try {
            pruneOldBackups(backupDirectory);
        } catch (IOException exception) {
            plugin.getLogger().warning(
                    "Could not remove old database backups: "
                            + exception.getMessage()
            );
        }

        return backupPath;
    }

    private void pruneOldBackups(Path backupDirectory)
            throws IOException {

        List<Path> backups = new ArrayList<>();

        try (var files = Files.list(backupDirectory)) {

            files.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString();

                        return name.matches(
                                "data-\\d{8}-\\d{6}-\\d{3}\\.db"
                        );
                    })
                    .forEach(backups::add);
        }

        backups.sort(
                Comparator.comparing(
                        (Path path) -> path.getFileName().toString()
                ).reversed()
        );

        for (int i = MAX_BACKUPS; i < backups.size(); i++) {
            Files.deleteIfExists(backups.get(i));
        }
    }

    private void migrateLegacyConfig(
            YamlConfiguration legacyConfig
    ) throws SQLException {

        if (isMigrationCompleted()) {
            return;
        }

        connection.setAutoCommit(false);

        try {
            ConfigurationSection ranks =
                    legacyConfig == null
                            ? null
                            : legacyConfig.getConfigurationSection("ranks");

            if (ranks != null) {

                for (String rank : ranks.getKeys(false)) {

                    List<String> permissions =
                            legacyConfig.getStringList(
                                    "ranks." + rank + ".permissions"
                            );

                    for (String permission : permissions) {

                        String normalizedPermission =
                                normalizePermission(permission);

                        if (normalizedPermission.isBlank()) {
                            continue;
                        }

                        boolean inserted = insertPermission(
                                rank,
                                normalizedPermission,
                                "SYSTEM_MIGRATION"
                        );

                        if (inserted) {
                            insertAudit(
                                    "MIGRATE_ADD",
                                    rank,
                                    normalizedPermission,
                                    "SYSTEM_MIGRATION"
                            );
                        }
                    }
                }
            }

            try (PreparedStatement statement =
                         connection.prepareStatement("""
                                 INSERT OR REPLACE INTO database_meta
                                 (meta_key, meta_value)
                                 VALUES (?, ?)
                                 """)) {

                statement.setString(1, MIGRATION_KEY);
                statement.setString(2, "true");
                statement.executeUpdate();
            }

            connection.commit();

            plugin.getLogger().info(
                    "Legacy config permission migration completed."
            );

        } catch (SQLException | RuntimeException exception) {

            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }

            throw exception;

        } finally {
            connection.setAutoCommit(true);
        }
    }

    private boolean isMigrationCompleted() throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT meta_value
                             FROM database_meta
                             WHERE meta_key = ?
                             """)) {

            statement.setString(1, MIGRATION_KEY);

            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        && Boolean.parseBoolean(result.getString(1));
            }
        }
    }

    private boolean insertPermission(
            String rank,
            String permission,
            String actor
    ) throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             INSERT OR IGNORE INTO rank_permissions
                             (rank, permission, created_by)
                             VALUES (?, ?, ?)
                             """)) {

            statement.setString(1, normalizeRank(rank));
            statement.setString(2, normalizePermission(permission));
            statement.setString(3, normalizeActor(actor));

            return statement.executeUpdate() > 0;
        }
    }

    private void insertAudit(
            String action,
            String rank,
            String permission,
            String actor
    ) throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             INSERT INTO audit_log
                             (action, rank, permission, actor)
                             VALUES (?, ?, ?, ?)
                             """)) {

            statement.setString(1, action);
            statement.setString(2, normalizeRank(rank));
            statement.setString(3, normalizePermission(permission));
            statement.setString(4, normalizeActor(actor));

            statement.executeUpdate();
        }
    }

    private void insertCommandAudit(
            String action,
            String rank,
            String command,
            String actor
    ) throws SQLException {

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             INSERT INTO command_audit_log
                             (action, rank, command, actor)
                             VALUES (?, ?, ?, ?)
                             """)) {

            statement.setString(1, action);
            statement.setString(2, normalizeRank(rank));
            statement.setString(3, normalizeCommand(command));
            statement.setString(4, normalizeActor(actor));

            statement.executeUpdate();
        }
    }

    public synchronized List<String> getPermissions(
            String rank
    ) throws SQLException {

        ensureOpen();

        List<String> permissions = new ArrayList<>();

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT permission
                             FROM rank_permissions
                             WHERE rank = ?
                             ORDER BY permission COLLATE NOCASE
                             """)) {

            statement.setString(1, normalizeRank(rank));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    permissions.add(result.getString("permission"));
                }
            }
        }

        return permissions;
    }

    public synchronized List<String> getRanks()
            throws SQLException {

        ensureOpen();

        List<String> ranks = new ArrayList<>();

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT rank FROM rank_permissions
                             UNION
                             SELECT rank FROM rank_commands
                             ORDER BY rank COLLATE NOCASE
                             """);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                ranks.add(result.getString("rank"));
            }
        }

        return ranks;
    }

    public synchronized boolean hasPermission(
            String rank,
            String permission
    ) throws SQLException {

        ensureOpen();

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT 1
                             FROM rank_permissions
                             WHERE rank = ? AND permission = ?
                             LIMIT 1
                             """)) {

            statement.setString(1, normalizeRank(rank));
            statement.setString(2, normalizePermission(permission));

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public synchronized boolean addPermission(
            String rank,
            String permission,
            String actor
    ) throws SQLException {

        ensureOpen();

        String normalizedRank = normalizeRank(rank);
        String normalizedPermission = normalizePermission(permission);

        if (normalizedRank.isBlank()
                || normalizedPermission.isBlank()) {
            throw new IllegalArgumentException(
                    "Rank and permission cannot be empty."
            );
        }

        connection.setAutoCommit(false);

        try {
            boolean inserted = insertPermission(
                    normalizedRank,
                    normalizedPermission,
                    actor
            );

            if (inserted) {
                insertAudit(
                        "ADD",
                        normalizedRank,
                        normalizedPermission,
                        actor
                );
            }

            connection.commit();
            return inserted;

        } catch (SQLException | RuntimeException exception) {

            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }

            throw exception;

        } finally {
            connection.setAutoCommit(true);
        }
    }

    public synchronized boolean removePermission(
            String rank,
            String permission,
            String actor
    ) throws SQLException {

        ensureOpen();

        String normalizedRank = normalizeRank(rank);
        String normalizedPermission = normalizePermission(permission);

        connection.setAutoCommit(false);

        try {
            int removed;

            try (PreparedStatement statement =
                         connection.prepareStatement("""
                                 DELETE FROM rank_permissions
                                 WHERE rank = ? AND permission = ?
                                 """)) {

                statement.setString(1, normalizedRank);
                statement.setString(2, normalizedPermission);

                removed = statement.executeUpdate();
            }

            if (removed > 0) {
                insertAudit(
                        "REMOVE",
                        normalizedRank,
                        normalizedPermission,
                        actor
                );
            }

            connection.commit();
            return removed > 0;

        } catch (SQLException | RuntimeException exception) {

            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }

            throw exception;

        } finally {
            connection.setAutoCommit(true);
        }
    }

    public synchronized List<String> getCommands(
            String rank
    ) throws SQLException {

        ensureOpen();

        List<String> commands = new ArrayList<>();

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT command
                             FROM rank_commands
                             WHERE rank = ?
                             ORDER BY command COLLATE NOCASE
                             """)) {

            statement.setString(1, normalizeRank(rank));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    commands.add(result.getString("command"));
                }
            }
        }

        return commands;
    }

    public synchronized boolean hasCommand(
            String rank,
            String command
    ) throws SQLException {

        ensureOpen();

        String normalizedCommand = normalizeCommand(command);

        if (normalizedCommand.isBlank()) {
            return false;
        }

        try (PreparedStatement statement =
                     connection.prepareStatement("""
                             SELECT 1
                             FROM rank_commands
                             WHERE rank = ? AND command = ?
                             LIMIT 1
                             """)) {

            statement.setString(1, normalizeRank(rank));
            statement.setString(2, normalizedCommand);

            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public synchronized boolean addCommand(
            String rank,
            String command,
            String actor
    ) throws SQLException {

        ensureOpen();

        String normalizedRank = normalizeRank(rank);
        String normalizedCommand = normalizeCommand(command);

        if (normalizedRank.isBlank() || normalizedCommand.isBlank()) {
            throw new IllegalArgumentException(
                    "Rank and valid command are required."
            );
        }

        connection.setAutoCommit(false);

        try {
            boolean inserted;

            try (PreparedStatement statement =
                         connection.prepareStatement("""
                                 INSERT OR IGNORE INTO rank_commands
                                 (rank, command, created_by)
                                 VALUES (?, ?, ?)
                                 """)) {

                statement.setString(1, normalizedRank);
                statement.setString(2, normalizedCommand);
                statement.setString(3, normalizeActor(actor));

                inserted = statement.executeUpdate() > 0;
            }

            if (inserted) {
                insertCommandAudit(
                        "ADD",
                        normalizedRank,
                        normalizedCommand,
                        actor
                );
            }

            connection.commit();
            return inserted;

        } catch (SQLException | RuntimeException exception) {

            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }

            throw exception;

        } finally {
            connection.setAutoCommit(true);
        }
    }

    public synchronized boolean removeCommand(
            String rank,
            String command,
            String actor
    ) throws SQLException {

        ensureOpen();

        String normalizedRank = normalizeRank(rank);
        String normalizedCommand = normalizeCommand(command);

        if (normalizedRank.isBlank() || normalizedCommand.isBlank()) {
            return false;
        }

        connection.setAutoCommit(false);

        try {
            int removed;

            try (PreparedStatement statement =
                         connection.prepareStatement("""
                                 DELETE FROM rank_commands
                                 WHERE rank = ? AND command = ?
                                 """)) {

                statement.setString(1, normalizedRank);
                statement.setString(2, normalizedCommand);

                removed = statement.executeUpdate();
            }

            if (removed > 0) {
                insertCommandAudit(
                        "REMOVE",
                        normalizedRank,
                        normalizedCommand,
                        actor
                );
            }

            connection.commit();
            return removed > 0;

        } catch (SQLException | RuntimeException exception) {

            try {
                connection.rollback();
            } catch (SQLException rollbackException) {
                exception.addSuppressed(rollbackException);
            }

            throw exception;

        } finally {
            connection.setAutoCommit(true);
        }
    }

    private String normalizeCommand(String command) {

        if (command == null) {
            return "";
        }

        String normalized = command.trim().toLowerCase(Locale.ROOT);

        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        if (!normalized.matches("[a-z0-9_.:-]+")) {
            return "";
        }

        return normalized;
    }

    private String normalizeRank(String rank) {
        return rank == null ? "" : rank.trim();
    }

    private String normalizePermission(String permission) {
        return permission == null
                ? ""
                : permission.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeActor(String actor) {
        if (actor == null || actor.isBlank()) {
            return "unknown";
        }

        return actor.trim();
    }

    private void ensureOpen() throws SQLException {
        if (connection == null || connection.isClosed()) {
            throw new SQLException(
                    "Database connection is not initialized."
            );
        }
    }

    @Override
    public synchronized void close() throws SQLException {

        if (connection == null) {
            return;
        }

        SQLException failure = null;

        try {
            if (!connection.isClosed()) {

                try (Statement statement = connection.createStatement();
                     ResultSet result = statement.executeQuery(
                             "PRAGMA wal_checkpoint(FULL)"
                     )) {

                    if (result.next() && result.getInt(1) != 0) {
                        throw new SQLException(
                                "SQLite WAL checkpoint could not complete."
                        );
                    }
                }
            }

        } catch (SQLException exception) {
            failure = exception;

        } finally {

            try {
                if (!connection.isClosed()) {
                    connection.close();
                }

            } catch (SQLException closeException) {

                if (failure != null) {
                    failure.addSuppressed(closeException);
                } else {
                    failure = closeException;
                }

            } finally {
                connection = null;
            }
        }

        if (failure != null) {
            throw failure;
        }
    }
}
