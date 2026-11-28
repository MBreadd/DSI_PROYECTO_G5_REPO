package pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.AccessTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.EscalationRecord;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.HardwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.NetworkTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.SoftwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.repositories.ITicketRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/** Repositorio persistente SQLite con soporte WAL, claves foráneas y rehidratación polimórfica de tickets. */
public class SqliteTicketRepository implements ITicketRepository {

    private final String jdbcUrl;
    private final boolean inMemory;
    private final Connection persistentMemoryConnection;
    private final ReentrantLock dbLock = new ReentrantLock();
    private final AtomicLong sequenceFloor = new AtomicLong(0L);

    public SqliteTicketRepository(String dbPath) {
        if (dbPath == null || dbPath.isBlank()) {
            throw new IllegalArgumentException("dbPath no puede estar vacío");
        }
        String trimmed = dbPath.trim();
        this.inMemory = ":memory:".equals(trimmed) || trimmed.startsWith("jdbc:sqlite::memory:");
        if (trimmed.startsWith("jdbc:sqlite:")) {
            this.jdbcUrl = trimmed;
        } else {
            if (!this.inMemory) {
                ensureParentDirectory(trimmed);
            }
            this.jdbcUrl = "jdbc:sqlite:" + trimmed;
        }
        try {
            this.persistentMemoryConnection = this.inMemory ? createConfiguredConnection() : null;
            initializeSchema();
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo inicializar el repositorio SQLite: " + ex.getMessage(), ex);
        }
    }

    private static void ensureParentDirectory(String filePath) {
        Path parent = Path.of(filePath).toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException ex) {
                throw new IllegalStateException("No se pudo crear el directorio de base de datos: " + parent, ex);
            }
        }
    }

    private Connection createConfiguredConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL;");
            stmt.execute("PRAGMA busy_timeout=5000;");
            stmt.execute("PRAGMA foreign_keys=ON;");
        }
        return conn;
    }

    private Connection acquireConnection() throws SQLException {
        if (inMemory) {
            return persistentMemoryConnection;
        }
        return createConfiguredConnection();
    }

    private void releaseConnection(Connection conn) {
        if (!inMemory && conn != null) {
            try {
                conn.close();
            } catch (SQLException ignored) {
            }
        }
    }

    private void initializeSchema() throws SQLException {
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS tickets (
                            id TEXT PRIMARY KEY,
                            code TEXT NOT NULL UNIQUE,
                            title TEXT NOT NULL,
                            description TEXT NOT NULL,
                            requester_id TEXT NOT NULL,
                            category TEXT NOT NULL,
                            impact TEXT NOT NULL,
                            urgency TEXT NOT NULL,
                            priority TEXT NOT NULL,
                            status TEXT NOT NULL,
                            current_level TEXT NOT NULL,
                            assigned_agent TEXT,
                            resolution_notes TEXT,
                            created_at TEXT NOT NULL,
                            due_at TEXT NOT NULL,
                            ola_due_at TEXT NOT NULL,
                            resolved_at TEXT,
                            near_breach_notified INTEGER NOT NULL DEFAULT 0
                        );
                        """);
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS escalation_records (
                            id TEXT PRIMARY KEY,
                            ticket_id TEXT NOT NULL,
                            from_level TEXT NOT NULL,
                            to_level TEXT NOT NULL,
                            reason TEXT NOT NULL,
                            timestamp TEXT NOT NULL,
                            FOREIGN KEY (ticket_id) REFERENCES tickets(id) ON DELETE CASCADE
                        );
                        """);
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tickets_created_at ON tickets(created_at DESC);");
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_escalation_ticket_id ON escalation_records(ticket_id);");
            }
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    @Override
    public void save(Ticket ticket) {
        Objects.requireNonNull(ticket, "ticket requerido");
        String insertTicketSql = """
                INSERT INTO tickets (
                    id, code, title, description, requester_id, category, impact, urgency,
                    priority, status, current_level, assigned_agent, resolution_notes,
                    created_at, due_at, ola_due_at, resolved_at, near_breach_notified
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
                """;
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            boolean prevAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(insertTicketSql)) {
                    ps.setString(1, ticket.getId());
                    ps.setString(2, ticket.getCode());
                    ps.setString(3, ticket.getTitle());
                    ps.setString(4, ticket.getDescription());
                    ps.setString(5, ticket.getRequesterId());
                    ps.setString(6, ticket.getCategory().name());
                    ps.setString(7, ticket.getImpact().name());
                    ps.setString(8, ticket.getUrgency().name());
                    ps.setString(9, ticket.getPriority().name());
                    ps.setString(10, ticket.getStatus().name());
                    ps.setString(11, ticket.getCurrentLevel().name());
                    setNullableString(ps, 12, ticket.getAssignedAgent());
                    setNullableString(ps, 13, ticket.getResolutionNotes());
                    ps.setString(14, ticket.getCreatedAt().toString());
                    ps.setString(15, ticket.getDueAt().toString());
                    ps.setString(16, ticket.getOlaDueAt().toString());
                    setNullableString(ps, 17, ticket.getResolvedAt() != null ? ticket.getResolvedAt().toString() : null);
                    ps.setInt(18, ticket.isNearBreachNotified() ? 1 : 0);
                    ps.executeUpdate();
                }
                insertEscalationRecords(conn, ticket.getEscalationHistory());
                conn.commit();
            } catch (SQLException ex) {
                rollbackQuietly(conn);
                throw ex;
            } finally {
                conn.setAutoCommit(prevAutoCommit);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error al guardar ticket en SQLite: " + ex.getMessage(), ex);
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    @Override
    public void update(Ticket ticket) {
        Objects.requireNonNull(ticket, "ticket requerido");
        String updateTicketSql = """
                UPDATE tickets SET
                    title = ?,
                    description = ?,
                    status = ?,
                    current_level = ?,
                    assigned_agent = ?,
                    resolution_notes = ?,
                    due_at = ?,
                    ola_due_at = ?,
                    resolved_at = ?,
                    near_breach_notified = ?
                WHERE id = ?;
                """;
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            boolean prevAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                int updatedRows;
                try (PreparedStatement ps = conn.prepareStatement(updateTicketSql)) {
                    ps.setString(1, ticket.getTitle());
                    ps.setString(2, ticket.getDescription());
                    ps.setString(3, ticket.getStatus().name());
                    ps.setString(4, ticket.getCurrentLevel().name());
                    setNullableString(ps, 5, ticket.getAssignedAgent());
                    setNullableString(ps, 6, ticket.getResolutionNotes());
                    ps.setString(7, ticket.getDueAt().toString());
                    ps.setString(8, ticket.getOlaDueAt().toString());
                    setNullableString(ps, 9, ticket.getResolvedAt() != null ? ticket.getResolvedAt().toString() : null);
                    ps.setInt(10, ticket.isNearBreachNotified() ? 1 : 0);
                    ps.setString(11, ticket.getId());
                    updatedRows = ps.executeUpdate();
                }
                if (updatedRows == 0) {
                    throw new NoSuchElementException("No existe un ticket en SQLite con id " + ticket.getId());
                }
                insertEscalationRecords(conn, ticket.getEscalationHistory());
                conn.commit();
            } catch (SQLException | RuntimeException ex) {
                rollbackQuietly(conn);
                throw ex;
            } finally {
                conn.setAutoCommit(prevAutoCommit);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error al actualizar ticket en SQLite: " + ex.getMessage(), ex);
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    @Override
    public Optional<Ticket> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT * FROM tickets WHERE id = ?;";
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    List<EscalationRecord> history = loadEscalationsForTicket(conn, id);
                    return Optional.of(mapRowToTicket(rs, history));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error al consultar ticket por id en SQLite: " + ex.getMessage(), ex);
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    @Override
    public List<Ticket> findAll() {
        return queryTickets("SELECT * FROM tickets ORDER BY created_at DESC;");
    }

    @Override
    public List<Ticket> findActiveTickets() {
        return queryTickets("SELECT * FROM tickets WHERE status NOT IN ('RESOLVED', 'CLOSED') ORDER BY created_at DESC;");
    }

    @Override
    public long nextSequenceNumber() {
        String sql = "SELECT COALESCE(MAX(CAST(SUBSTR(code, 5) AS INTEGER)), 0) + 1 AS next_seq FROM tickets;";
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                long dbNext = rs.next() ? rs.getLong("next_seq") : 1L;
                long next = Math.max(dbNext, sequenceFloor.get() + 1L);
                sequenceFloor.set(next);
                return next;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Error al calcular el siguiente correlativo en SQLite: " + ex.getMessage(), ex);
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    private List<Ticket> queryTickets(String sql) {
        dbLock.lock();
        Connection conn = null;
        try {
            conn = acquireConnection();
            Map<String, List<EscalationRecord>> escalationsByTicket = loadAllEscalations(conn);
            List<Ticket> result = new ArrayList<>();
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    String ticketId = rs.getString("id");
                    List<EscalationRecord> history = escalationsByTicket.getOrDefault(ticketId, List.of());
                    result.add(mapRowToTicket(rs, history));
                }
            }
            return List.copyOf(result);
        } catch (SQLException ex) {
            throw new IllegalStateException("Error al listar tickets en SQLite: " + ex.getMessage(), ex);
        } finally {
            releaseConnection(conn);
            dbLock.unlock();
        }
    }

    private void insertEscalationRecords(Connection conn, List<EscalationRecord> records) throws SQLException {
        if (records == null || records.isEmpty()) {
            return;
        }
        String sql = """
                INSERT OR IGNORE INTO escalation_records (
                    id, ticket_id, from_level, to_level, reason, timestamp
                ) VALUES (?, ?, ?, ?, ?, ?);
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (EscalationRecord record : records) {
                ps.setString(1, record.id());
                ps.setString(2, record.ticketId());
                ps.setString(3, record.fromLevel().name());
                ps.setString(4, record.toLevel().name());
                ps.setString(5, record.reason());
                ps.setString(6, record.timestamp().toString());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<EscalationRecord> loadEscalationsForTicket(Connection conn, String ticketId) throws SQLException {
        String sql = "SELECT * FROM escalation_records WHERE ticket_id = ? ORDER BY timestamp ASC;";
        List<EscalationRecord> records = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ticketId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    records.add(mapEscalationRow(rs));
                }
            }
        }
        return records;
    }

    private Map<String, List<EscalationRecord>> loadAllEscalations(Connection conn) throws SQLException {
        String sql = "SELECT * FROM escalation_records ORDER BY timestamp ASC;";
        Map<String, List<EscalationRecord>> grouped = new HashMap<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                EscalationRecord record = mapEscalationRow(rs);
                grouped.computeIfAbsent(record.ticketId(), ignored -> new ArrayList<>()).add(record);
            }
        }
        return grouped;
    }

    private static EscalationRecord mapEscalationRow(ResultSet rs) throws SQLException {
        return new EscalationRecord(
                rs.getString("id"),
                rs.getString("ticket_id"),
                SupportLevel.valueOf(rs.getString("from_level")),
                SupportLevel.valueOf(rs.getString("to_level")),
                rs.getString("reason"),
                Instant.parse(rs.getString("timestamp"))
        );
    }

    private static Ticket mapRowToTicket(ResultSet rs, List<EscalationRecord> history) throws SQLException {
        String id = rs.getString("id");
        String code = rs.getString("code");
        String title = rs.getString("title");
        String description = rs.getString("description");
        String requesterId = rs.getString("requester_id");
        TicketCategory category = TicketCategory.valueOf(rs.getString("category"));
        ImpactLevel impact = ImpactLevel.valueOf(rs.getString("impact"));
        UrgencyLevel urgency = UrgencyLevel.valueOf(rs.getString("urgency"));
        PriorityLevel priority = PriorityLevel.valueOf(rs.getString("priority"));
        TicketStatus status = TicketStatus.valueOf(rs.getString("status"));
        SupportLevel currentLevel = SupportLevel.valueOf(rs.getString("current_level"));
        String assignedAgent = rs.getString("assigned_agent");
        String resolutionNotes = rs.getString("resolution_notes");
        Instant createdAt = Instant.parse(rs.getString("created_at"));
        Instant dueAt = Instant.parse(rs.getString("due_at"));
        Instant olaDueAt = Instant.parse(rs.getString("ola_due_at"));
        String resolvedAtStr = rs.getString("resolved_at");
        Instant resolvedAt = resolvedAtStr != null ? Instant.parse(resolvedAtStr) : null;
        boolean nearBreachNotified = rs.getInt("near_breach_notified") != 0;

        return switch (category) {
            case HARDWARE -> new HardwareTicket(
                    id, code, title, description, requesterId,
                    impact, urgency, priority, status, currentLevel,
                    assignedAgent, resolutionNotes, createdAt, dueAt,
                    olaDueAt, resolvedAt, nearBreachNotified, history
            );
            case SOFTWARE -> new SoftwareTicket(
                    id, code, title, description, requesterId,
                    impact, urgency, priority, status, currentLevel,
                    assignedAgent, resolutionNotes, createdAt, dueAt,
                    olaDueAt, resolvedAt, nearBreachNotified, history
            );
            case NETWORK -> new NetworkTicket(
                    id, code, title, description, requesterId,
                    impact, urgency, priority, status, currentLevel,
                    assignedAgent, resolutionNotes, createdAt, dueAt,
                    olaDueAt, resolvedAt, nearBreachNotified, history
            );
            case ACCESS -> new AccessTicket(
                    id, code, title, description, requesterId,
                    impact, urgency, priority, status, currentLevel,
                    assignedAgent, resolutionNotes, createdAt, dueAt,
                    olaDueAt, resolvedAt, nearBreachNotified, history
            );
        };
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }

    private static void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (SQLException ignored) {
        }
    }
}
