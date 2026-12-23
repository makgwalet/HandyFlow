package za.co.handyflow.platform.tasks.application.internal;

import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.tasks.domain.rules.TasksAccessRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksBoardAccessRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksActivityRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksBulkRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksChecklistRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksCsv;
import za.co.handyflow.platform.tasks.domain.rules.TasksDigestRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksLinkRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksNotifyRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksRecurrenceRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksSavedFilterRules;
import za.co.handyflow.platform.tasks.domain.rules.TasksTagRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.*;
import za.co.handyflow.platform.tasks.domain.model.*;
import za.co.handyflow.platform.tasks.domain.repository.*;
import za.co.handyflow.platform.tasks.dto.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TasksService {

    private final TaskBoardRepository   boardRepo;
    private final TaskColumnRepository  columnRepo;
    private final TaskRepository        taskRepo;
    private final TaskCommentRepository commentRepo;
    private final TaskTimeLogRepository timeLogRepo;
    private final TaskAttachmentRepository attachmentRepo;
    private final TaskChecklistItemRepository checklistRepo;
    private final JdbcTemplate          jdbc;

    /** Optional: refuses giving a task to a new person once the company's Tasks plan limit is reached under ENFORCE (0959). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TasksPlanLimitService planLimits;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TasksApprovalService approvals;
    private final NotificationService   notificationService;
    private final TasksBoardPdfGenerator boardPdfGenerator;
    private final FileStorageService    fileStorageService;
    private final UserRecipientResolver userRecipientResolver;

    @Value("${tasks.attachments.max-size-mb:20}")
    private long maxAttachmentSizeMb = 20;

    // Basic guard against accidentally serving directly-executable content back out of
    // what's currently local disk (and will eventually be a shared object store) — not a
    // substitute for real malware scanning, which is a separate infra concern (e.g. ClamAV)
    // out of scope for this dev-stage implementation.
    private static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            "exe", "sh", "bat", "cmd", "msi", "jar", "com", "scr", "ps1");

    // ── Summary ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public TasksSummaryResponse getSummary(TenantId tenantId, UUID userId) {
        Set<UUID> hidden = hiddenBoardIds(tenantId);
        if (!hidden.isEmpty()) return summaryWithout(tenantId, userId, hidden);
        // Use isDoneColumn flag as the source of truth for completed count.
        // The status field may lag when tasks are created directly into non-default columns.
        Long doneByColumn = jdbc.queryForObject(
                "SELECT COUNT(t.id) FROM tasks t " +
                        "JOIN task_columns tc ON tc.id = t.column_id " +
                        "JOIN task_boards tb ON tb.id = t.board_id AND tb.archived = false " +
                        "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND tc.is_done_column = true",
                Long.class, tenantId.getValue());
        long doneCount  = doneByColumn != null ? doneByColumn : 0;

        long todo       = taskRepo.countByStatus(tenantId, "TODO");
        long inProgress = taskRepo.countByStatus(tenantId, "IN_PROGRESS");
        long inReview   = taskRepo.countByStatus(tenantId, "IN_REVIEW");
        long overdue    = taskRepo.countOverdue(tenantId, Task.today());
        long mine       = userId != null ? taskRepo.countMyTasks(tenantId, userId) : 0;
        long blocked    = taskRepo.countByStatus(tenantId, "BLOCKED");
        long total      = todo + inProgress + inReview + blocked + doneCount;
        return new TasksSummaryResponse(total, todo, inProgress, inReview, doneCount, overdue, mine);
    }

    /** The same counts as getSummary, leaving out tasks on boards the viewer may not open. */
    private TasksSummaryResponse summaryWithout(TenantId tenantId, UUID userId, Set<UUID> hidden) {
        String marks = String.join(",", java.util.Collections.nCopies(hidden.size(), "?"));
        String base = "SELECT COUNT(t.id) FROM tasks t JOIN task_boards tb ON tb.id = t.board_id AND tb.archived = false " +
                "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.board_id NOT IN (" + marks + ")";
        java.util.function.BiFunction<String, Object[], Long> count = (extra, extraArgs) -> {
            List<Object> args = new ArrayList<>();
            args.add(tenantId.getValue());
            args.addAll(hidden);
            args.addAll(java.util.Arrays.asList(extraArgs));
            Long n = jdbc.queryForObject(base + extra, Long.class, args.toArray());
            return n == null ? 0L : n;
        };
        long done = jdbc.queryForObject(
                "SELECT COUNT(t.id) FROM tasks t JOIN task_columns tc ON tc.id = t.column_id " +
                        "JOIN task_boards tb ON tb.id = t.board_id AND tb.archived = false " +
                        "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND tc.is_done_column = true AND t.board_id NOT IN (" + marks + ")",
                Long.class, java.util.stream.Stream.concat(java.util.stream.Stream.of((Object) tenantId.getValue()), hidden.stream()).toArray());
        long todo = count.apply(" AND t.status = ?", new Object[]{"TODO"});
        long inProgress = count.apply(" AND t.status = ?", new Object[]{"IN_PROGRESS"});
        long inReview = count.apply(" AND t.status = ?", new Object[]{"IN_REVIEW"});
        long blocked = count.apply(" AND t.status = ?", new Object[]{"BLOCKED"});
        long overdue = count.apply(" AND t.due_date < ? AND t.status NOT IN ('DONE','CANCELLED')", new Object[]{java.sql.Date.valueOf(Task.today())});
        long mine = userId == null ? 0 : count.apply(" AND t.assignee_id = ? AND t.status NOT IN ('DONE','CANCELLED')", new Object[]{userId});
        long total = todo + inProgress + inReview + blocked + done;
        return new TasksSummaryResponse(total, todo, inProgress, inReview, done, overdue, mine);
    }

    // ── Boards ────────────────────────────────────────────────────────────────

    /**
     * Lists the tenant's active boards. A tenant that has never had a board gets a default one on
     * first load, so a new tenant lands on a usable board instead of an empty state (and the
     * "default board cannot be archived" rule can finally apply).
     */
    @Transactional
    public List<BoardResponse> getBoards(TenantId tenantId) {
        if (!boardRepo.existsByTenantId(tenantId)) {
            createBoardWithDefaultColumns(tenantId, "General", "Your default task board",
                    "#3B82F6", true, null);
        }
        Set<UUID> hidden = hiddenBoardIds(tenantId);
        return boardRepo
                .findByTenantIdAndArchivedFalseOrderByIsDefaultDescCreatedAtAsc(tenantId)
                .stream()
                .filter(b -> !hidden.contains(b.getId()))
                .map(b -> toBoardResponse(b, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public BoardResponse getBoard(TenantId tenantId, UUID boardId) {
        return toBoardResponse(findBoard(tenantId, boardId), false);
    }

    @Transactional
    public BoardResponse createBoard(TenantId tenantId, UUID createdBy, CreateBoardRequest req) {
        return createBoardWithDefaultColumns(tenantId, req.name(), req.description(),
                req.color(), false, createdBy);
    }

    private BoardResponse createBoardWithDefaultColumns(TenantId tenantId, String name, String description,
                                                        String color, boolean isDefault, UUID createdBy) {
        TaskBoard board = TaskBoard.create(tenantId, name, description, color, isDefault, createdBy);
        boardRepo.save(board);

        List.of(
                TaskColumn.create(board.getId(), tenantId.getValue(), "To Do",       "#94A3B8", 0, false, TaskCategory.TODO),
                TaskColumn.create(board.getId(), tenantId.getValue(), "In Progress", "#3B82F6", 1, false, TaskCategory.IN_PROGRESS),
                TaskColumn.create(board.getId(), tenantId.getValue(), "In Review",   "#F59E0B", 2, false, TaskCategory.IN_REVIEW),
                TaskColumn.create(board.getId(), tenantId.getValue(), "Done",        "#10B981", 3, true,  TaskCategory.DONE)
        ).forEach(columnRepo::save);

        log.info("Created board={} tenant={} default={}", board.getId(), tenantId, isDefault);
        return toBoardResponse(board, false);
    }

    @Transactional
    public BoardResponse updateBoard(TenantId tenantId, UUID boardId, CreateBoardRequest req) {
        TaskBoard board = findBoard(tenantId, boardId);
        board.update(req.name(), req.description(), req.color());
        boardRepo.save(board);
        return toBoardResponse(board, false);
    }

    @Transactional
    public void archiveBoard(TenantId tenantId, UUID boardId) {
        TaskBoard board = findBoard(tenantId, boardId);
        if (board.isDefault()) throw new HandyFlowException(
                "The default board cannot be archived", HttpStatus.BAD_REQUEST, "DEFAULT_BOARD");
        board.archive();
        boardRepo.save(board);
    }

    // ── Board access ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public BoardAccessResponse getBoardAccess(TenantId tenantId, UUID boardId) {
        TaskBoard board = findBoard(tenantId, boardId);
        List<UserOptionResponse> members = jdbc.query(
                "SELECT u.id, u.first_name || ' ' || u.last_name AS name FROM task_board_members m JOIN users u ON u.id = m.user_id " +
                        "WHERE m.board_id = ? ORDER BY u.first_name, u.last_name",
                (rs, n) -> new UserOptionResponse(UUID.fromString(rs.getString("id")), rs.getString("name")), boardId);
        return new BoardAccessResponse(board.getVisibility(), members);
    }

    /**
     * Sets who can see a board. Members must be active users of this company. A members-only board needs at least one member.
     * The change is recorded in task_board_audit.
     */
    @Transactional
    public BoardAccessResponse updateBoardAccess(TenantId tenantId, UUID boardId, UpdateBoardAccessRequest req, UUID actorId) {
        TaskBoard board = findBoard(tenantId, boardId);
        String visibility;
        List<UUID> wanted;
        try {
            visibility = TasksBoardAccessRules.requireVisibility(req.visibility());
            wanted = TasksBoardAccessRules.requireMembers(visibility, req.memberIds());
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_BOARD_ACCESS");
        }
        if (!wanted.isEmpty()) {
            String marks = String.join(",", java.util.Collections.nCopies(wanted.size(), "?"));
            List<Object> args = new ArrayList<>();
            args.add(tenantId.getValue());
            args.addAll(wanted);
            Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND id IN (" + marks + ")",
                    Integer.class, args.toArray());
            if (ok == null || ok != wanted.size()) throw new HandyFlowException(
                    "Every member must be an active user of your company", HttpStatus.BAD_REQUEST, "INVALID_BOARD_ACCESS");
        }
        Set<UUID> current = new java.util.HashSet<>();
        jdbc.query("SELECT user_id FROM task_board_members WHERE board_id = ?", rs -> { current.add(UUID.fromString(rs.getString("user_id"))); }, boardId);
        TasksBoardAccessRules.Change change = TasksBoardAccessRules.change(current, wanted);
        String oldVisibility = board.getVisibility();
        for (UUID id : change.add()) {
            jdbc.update("INSERT INTO task_board_members (board_id, user_id, tenant_id, added_by) VALUES (?, ?, ?, ?)",
                    boardId, id, tenantId.getValue(), actorId);
        }
        for (UUID id : change.remove()) jdbc.update("DELETE FROM task_board_members WHERE board_id = ? AND user_id = ?", boardId, id);
        board.setVisibility(visibility);
        boardRepo.save(board);
        if (!oldVisibility.equals(visibility) || !change.isEmpty()) {
            jdbc.update("INSERT INTO task_board_audit (id, tenant_id, board_id, user_id, user_name, kind, detail) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), boardId, actorId, resolveUserName(actorId), TasksBoardAccessRules.ACCESS_CHANGED,
                    TasksBoardAccessRules.describeChange(oldVisibility, visibility, change.add().size(), change.remove().size()));
        }
        return getBoardAccess(tenantId, boardId);
    }

    @Transactional(readOnly = true)
    public List<BoardAuditResponse> getBoardAudit(TenantId tenantId, UUID boardId) {
        findBoard(tenantId, boardId);
        return jdbc.query(
                "SELECT id, user_id, user_name, kind, detail, created_at FROM task_board_audit WHERE board_id = ? AND tenant_id = ? " +
                        "ORDER BY created_at DESC, id LIMIT 100",
                (rs, n) -> new BoardAuditResponse(UUID.fromString(rs.getString("id")),
                        rs.getString("user_id") == null ? null : UUID.fromString(rs.getString("user_id")),
                        rs.getString("user_name"), rs.getString("kind"), rs.getString("detail"), rs.getTimestamp("created_at").toInstant()),
                boardId, tenantId.getValue());
    }

    // ── Columns ───────────────────────────────────────────────────────────────

    @Transactional
    public ColumnResponse addColumn(TenantId tenantId, UUID boardId, CreateColumnRequest req) {
        findBoard(tenantId, boardId);
        TaskColumn col = TaskColumn.create(boardId, tenantId.getValue(),
                req.name(), req.color(), req.sortOrder(), req.isDoneColumn(),
                TaskCategory.parseOrNull(req.category()));
        columnRepo.save(col);
        return toColumnResponse(col, null);
    }

    @Transactional
    public ColumnResponse updateColumn(TenantId tenantId, UUID boardId, UUID columnId, CreateColumnRequest req) {
        findBoard(tenantId, boardId);
        TaskColumn col = findColumn(tenantId, boardId, columnId);
        col.update(req.name(), req.color(), req.sortOrder(), req.isDoneColumn());
        col.applyCategory(TaskCategory.parseOrNull(req.category()));
        columnRepo.save(col);
        syncTaskStatuses(tenantId, col);   // tasks already in the column follow a changed category
        return toColumnResponse(col, null);
    }

    @Transactional
    public void deleteColumn(TenantId tenantId, UUID boardId, UUID columnId) {
        findBoard(tenantId, boardId);
        TaskColumn column = findColumn(tenantId, boardId, columnId);
        List<TaskColumn> allCols = columnRepo.findByBoardIdOrderBySortOrderAsc(boardId);
        if (allCols.size() <= 1) throw new HandyFlowException(
                "Cannot delete the only column on a board", HttpStatus.BAD_REQUEST, "LAST_COLUMN");
        // Tasks move to another column of THIS board. Soft-deleted tasks move too: they still
        // reference the column, and deleting it underneath them would violate the foreign key.
        TaskColumn target = allCols.stream()
                .filter(c -> !c.getId().equals(column.getId())).findFirst().orElseThrow();
        jdbc.update("UPDATE tasks SET column_id = ? WHERE column_id = ? AND tenant_id = ?",
                target.getId(), column.getId(), tenantId.getValue());
        syncTaskStatuses(tenantId, target);
        columnRepo.delete(column);
    }

    /** A column's category is the status of every live task in it; call after the category or membership changes. */
    private void syncTaskStatuses(TenantId tenantId, TaskColumn col) {
        String category = col.getCategory().name();
        jdbc.update("UPDATE tasks SET status = ?, " +
                        "completed_at = CASE WHEN ? = 'DONE' THEN COALESCE(completed_at, NOW()) ELSE NULL END " +
                        "WHERE column_id = ? AND tenant_id = ? AND deleted_at IS NULL " +
                        "AND status <> 'CANCELLED' AND status <> ?",
                category, category, col.getId(), tenantId.getValue(), category);
    }

    // ── Tasks ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<TaskResponse> getBoardTasks(TenantId tenantId, UUID boardId, Pageable pageable) {
        findBoard(tenantId, boardId);
        List<TaskResponse> content = loadAllTasksForBoard(boardId);

        int start = (int) Math.min(pageable.getOffset(), content.size());
        int end   = Math.min(start + pageable.getPageSize(), content.size());
        return new PageImpl<>(content.subList(start, end), pageable, content.size());
    }

    /**
     * Batch-efficient, unpaginated load of every task on a board — shared by
     * getBoardTasks() (which then pages the result) and exportBoardPdf()
     * (which needs the full set, grouped by column, with no page cutoff).
     */
    private List<TaskResponse> loadAllTasksForBoard(UUID boardId) {
        List<Task> tasks = taskRepo.findByBoardIdAndDeletedAtIsNullOrderBySortOrderAscCreatedAtAsc(boardId);
        // One shared mapper, so the board list, the export and every other list build the same card (names, counts, hours, checklist, tags, repeats).
        return toTaskResponses(tasks);
    }

    // ── Export ────────────────────────────────────────────────────────────────

    /**
     * FIX: "board/task export" gap — no CSV or PDF export of a board's tasks
     * existed at all, despite the audit calling it out as useful for a
     * status report to a client or manager without platform access.
     */
    @Transactional(readOnly = true)
    public byte[] exportBoardPdf(TenantId tenantId, UUID boardId) {
        TaskBoard board = findBoard(tenantId, boardId);
        List<TaskColumn> columns = columnRepo.findByBoardIdOrderBySortOrderAsc(boardId);
        List<TaskResponse> tasks = loadAllTasksForBoard(boardId);
        return boardPdfGenerator.generate(board, columns, tasks, resolveTenantName(tenantId));
    }

    /**
     * FIX: "time-log report" gap — TaskTimeLog captures exactly the
     * billing/timesheet data the audit flagged as missing an export path
     * for, despite the Accountant module having a similar time-tracking →
     * billing pipeline this could plug into. CSV rather than PDF: it's the
     * format that actually imports into a billing/payroll tool, where a
     * PDF status report is meant to be read, not re-parsed.
     */
    @Transactional(readOnly = true)
    public String exportBoardTimesheetCsv(TenantId tenantId, UUID boardId) {
        findBoard(tenantId, boardId);
        List<Task> tasks = taskRepo.findByBoardIdAndDeletedAtIsNullOrderBySortOrderAscCreatedAtAsc(boardId);
        List<UUID> taskIds = tasks.stream().map(Task::getId).toList();
        Map<UUID, String> taskTitles = tasks.stream()
                .collect(Collectors.toMap(Task::getId, Task::getTitle));

        // Batch-loaded (see TaskTimeLogRepository.findByTaskIdInOrderByLoggedDateDesc) —
        // same N+1 avoidance as everywhere else time logs get pulled for a whole board.
        List<TaskTimeLog> logs = taskIds.isEmpty()
                ? List.of()
                : timeLogRepo.findByTaskIdInOrderByLoggedDateDesc(taskIds);

        StringBuilder csv = new StringBuilder();
        csv.append("Date,User,Task,Hours,Description\n");
        for (TaskTimeLog log : logs) {
            csv.append(TasksCsv.plain(log.getLoggedDate() != null ? log.getLoggedDate().toString() : "")).append(',')
                    .append(TasksCsv.text(log.getUserName())).append(',')
                    .append(TasksCsv.text(taskTitles.getOrDefault(log.getTaskId(), "Deleted task"))).append(',')
                    .append(TasksCsv.plain(log.getHours() != null ? log.getHours().toPlainString() : "0")).append(',')
                    .append(TasksCsv.text(log.getDescription()))
                    .append('\n');
        }
        return csv.toString();
    }

    /**
     * ASSUMPTION: guesses a `tenants` table with a `name` column, same
     * defensive try/catch-and-fall-back-to-null style as resolveUserName()
     * below. Verify against the real schema — if it's wrong, the PDF header
     * just omits the tenant line rather than failing the export.
     */
    private String resolveTenantName(TenantId tenantId) {
        try {
            return jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, tenantId.getValue());
        } catch (Exception e) {
            return null;
        }
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> getMyTasks(TenantId tenantId, UUID userId) {
        return toTaskResponses(withoutHiddenBoards(tenantId, taskRepo.findMyTasks(tenantId, userId)));
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> getOverdueTasks(TenantId tenantId) {
        return toTaskResponses(withoutHiddenBoards(tenantId, taskRepo.findOverdue(tenantId, Task.today())));
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> getLinkedTasks(TenantId tenantId, String entityType, UUID entityId) {
        return toTaskResponses(withoutHiddenBoards(tenantId, taskRepo.findByLinkedEntity(tenantId, entityType, entityId)));
    }

    @Transactional(readOnly = true)
    public TaskResponse getTask(TenantId tenantId, UUID taskId) {
        return toTaskResponse(findTask(tenantId, taskId), true);
    }

    @Transactional
    public TaskResponse createTask(TenantId tenantId, UUID boardId, UUID createdBy, CreateTaskRequest req) {
        findBoard(tenantId, boardId);
        validateAssignee(tenantId, req.assigneeId());
        if (planLimits != null) planLimits.checkAssign(tenantId, req.assigneeId());
        validateLinkType(req.linkedEntityType());
        if ((req.linkedEntityType() == null) != (req.linkedEntityId() == null)) {
            throw new HandyFlowException("A linked record needs both a type and an id",
                    HttpStatus.BAD_REQUEST, "INVALID_LINK");
        }
        requireLinkedRecord(tenantId, req.linkedEntityType(), req.linkedEntityId());
        List<String> tags = cleanTags(req.tags());
        requireRecurrenceOk(req.recurrenceUnit(), req.recurrenceEvery(), req.dueDate());

        // A client-supplied column must belong to THIS board and tenant.
        TaskColumn column;
        if (req.columnId() != null) {
            column = findColumn(tenantId, boardId, req.columnId());
        } else {
            column = columnRepo.findFirstByBoardIdOrderBySortOrderAsc(boardId)
                    .orElseThrow(() -> new HandyFlowException(
                            "Board has no columns", HttpStatus.BAD_REQUEST, "NO_COLUMNS"));
        }
        UUID columnId = column.getId();

        // Next position = one past the current maximum (counting rows collides after deletes).
        int sortOrder = taskRepo.findByColumnIdAndDeletedAtIsNullOrderBySortOrderAsc(columnId).stream()
                .mapToInt(Task::getSortOrder).max().orElse(-1) + 1;
        Task task = Task.create(tenantId, boardId, columnId,
                req.title(), req.description(), req.priority(),
                req.assigneeId(), req.dueDate(), req.estimatedHours(), sortOrder,
                req.linkedEntityType(), req.linkedEntityId(), createdBy);
        task.applyCategory(column.getCategory());   // status follows the column it is created in
        taskRepo.save(task);
        if (!tags.isEmpty()) writeTags(tenantId, task.getId(), tags);
        if (req.recurrenceUnit() != null) writeRecurrence(tenantId, task.getId(), req.recurrenceUnit(), req.recurrenceEvery());
        log.info("Created task={} board={} column={}", task.getId(), boardId, columnId);
        recordActivityBy(tenantId, task.getId(), createdBy, TasksActivityRules.TASK_CREATED, TasksActivityRules.created(task.getTitle()));
        if (task.getAssigneeId() != null) {
            recordActivityBy(tenantId, task.getId(), createdBy, TasksActivityRules.TASK_ASSIGNED,
                    TasksActivityRules.assigned(resolveUserName(task.getAssigneeId())));
        }
        notifyAssignment(tenantId, task, createdBy);
        return toTaskResponse(task, false);
    }

    @Transactional
    public TaskResponse updateTask(TenantId tenantId, UUID taskId, UpdateTaskRequest req, UUID updatedBy) {
        Task task = findTask(tenantId, taskId);
        validateAssignee(tenantId, req.assigneeId());
        if (planLimits != null && req.assigneeId() != null && !req.assigneeId().equals(task.getAssigneeId())) planLimits.checkAssign(tenantId, req.assigneeId());
        if (approvals != null && req.assigneeId() != null && !req.assigneeId().equals(task.getAssigneeId())) approvals.requireAssigneeAllowed(tenantId, taskId, req.assigneeId());
        validateLinkType(req.linkedEntityType());
        if (!req.clearLink()) requireLinkedRecord(tenantId, req.linkedEntityType(), req.linkedEntityId());
        List<String> tags = req.tags() == null ? null : cleanTags(req.tags());
        // What the task will repeat as, and its due date, once this change is applied.
        TaskRecurrence existing = recurrenceOf(taskId);
        String newUnit = req.clearRecurrence() ? null : req.recurrenceUnit() != null ? req.recurrenceUnit() : existing == null ? null : existing.unit();
        Integer newEvery = req.clearRecurrence() ? null : req.recurrenceUnit() != null ? req.recurrenceEvery() : existing == null ? null : existing.every();
        java.time.LocalDate newDue = req.clearDueDate() ? null : req.dueDate() != null ? req.dueDate() : task.getDueDate();
        requireRecurrenceOk(newUnit, newEvery, newDue);
        UUID previousAssignee = task.getAssigneeId();
        java.time.LocalDate previousDue = task.getDueDate();
        String previousPriority = task.getPriority();
        String previousLinkType = task.getLinkedEntityType();
        task.update(req.title(), req.description(), req.priority(),
                req.assigneeId(), req.dueDate(), req.estimatedHours(),
                req.linkedEntityType(), req.linkedEntityId(),
                req.clearAssignee(), req.clearDueDate(), req.clearDescription(),
                req.clearEstimatedHours(), req.clearLink());
        taskRepo.save(task);
        if (tags != null) writeTags(tenantId, task.getId(), tags);
        // Only a real change to how it repeats lets the next completion make a copy again; saving the same setting does not.
        if (!java.util.Objects.equals(existing == null ? null : existing.unit(), newUnit)
                || !java.util.Objects.equals(existing == null ? null : existing.every(), newEvery)) {
            writeRecurrence(tenantId, task.getId(), newUnit, newEvery);
        }
        recordUpdateActivity(tenantId, task, updatedBy, previousAssignee, previousDue, previousPriority, previousLinkType);
        boolean reassigned = task.getAssigneeId() != null && !task.getAssigneeId().equals(previousAssignee);
        if (reassigned) {
            notifyAssignment(tenantId, task, updatedBy);
        }
        return toTaskResponse(task, false);
    }

    @Transactional
    public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req) {
        return moveTask(tenantId, taskId, req, null);
    }

    @Transactional
    public TaskResponse moveTask(TenantId tenantId, UUID taskId, MoveTaskRequest req, UUID actorId) {
        Task task = findTask(tenantId, taskId);
        UUID fromColumnId = task.getColumnId();
        // The target column must belong to the task's own board (and so to this tenant).
        TaskColumn col = findColumn(tenantId, task.getBoardId(), req.columnId());
        boolean wasDone = task.getCompletedAt() != null;
        // A task with an approver can only be finished by that person or a Tasks administrator.
        if (approvals != null && !wasDone && col.getCategory() == TaskCategory.DONE) approvals.requireMayComplete(tenantId, taskId, actorId);
        task.moveToColumn(col.getId(), col.getCategory());   // status follows the column, in the entity
        if (!col.getId().equals(fromColumnId)) {
            recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.TASK_MOVED,
                    TasksActivityRules.moved(fetchColumnName(fromColumnId), col.getName()));
        }

        // Place the task at the requested position and renumber the column 0..n-1, so ordering is
        // stable and never collides (the UI used to send 0 every time and nothing honoured it).
        List<Task> siblings = new ArrayList<>(
                taskRepo.findByColumnIdAndDeletedAtIsNullOrderBySortOrderAsc(col.getId()));
        siblings.removeIf(t -> t.getId().equals(task.getId()));
        int index = Math.max(0, Math.min(req.sortOrder(), siblings.size()));
        siblings.add(index, task);
        for (int i = 0; i < siblings.size(); i++) siblings.get(i).reposition(i);
        taskRepo.saveAll(siblings);
        if (!wasDone && task.getCompletedAt() != null) createNextCopy(tenantId, task, actorId);
        return toTaskResponse(task, false);
    }

    @Transactional
    public TaskResponse completeTask(TenantId tenantId, UUID taskId) {
        return completeTask(tenantId, taskId, true, null);
    }

    @Transactional
    public TaskResponse completeTask(TenantId tenantId, UUID taskId, boolean canManage, UUID userId) {
        Task task = findTask(tenantId, taskId);
        requireMayChangeProgress(task, canManage, userId);
        if (approvals != null && task.getCompletedAt() == null) approvals.requireMayComplete(tenantId, taskId, userId);
        columnRepo.findByBoardIdOrderBySortOrderAsc(task.getBoardId()).stream()
                .filter(TaskColumn::isDoneColumn).findFirst()
                .ifPresent(done -> task.moveToColumn(done.getId(), TaskCategory.DONE));
        task.complete();
        taskRepo.save(task);
        recordActivityBy(tenantId, taskId, userId, TasksActivityRules.TASK_COMPLETED, null);
        createNextCopy(tenantId, task, userId);
        return toTaskResponse(task, false);
    }

    private void requireMayChangeProgress(Task task, boolean canManage, UUID userId) {
        if (!TasksAccessRules.mayChangeProgress(canManage, userId, task.getAssigneeId(), task.getCreatedBy())) {
            throw new org.springframework.security.access.AccessDeniedException("You can only do this on tasks assigned to you or created by you");
        }
    }

    @Transactional
    public void deleteTask(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        jdbc.update("UPDATE tasks SET deleted_at = NOW() WHERE id = ?", taskId);
    }

    // ── Comments ──────────────────────────────────────────────────────────────

    @Transactional
    public TaskResponse addComment(TenantId tenantId, UUID taskId,
                                   AddTaskCommentRequest req, UUID authorId, String authorName) {
        Task task = findTask(tenantId, taskId);
        commentRepo.save(TaskComment.create(taskId, tenantId.getValue(), authorId, authorName, req.body()));
        recordActivity(tenantId, taskId, authorId, authorName, TasksActivityRules.COMMENT_ADDED, null);
        notifyComment(tenantId, task, authorId, authorName, req.mentionIds());
        return toTaskResponse(task, true);
    }

    @Transactional(readOnly = true)
    public List<TaskCommentResponse> getComments(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        return commentRepo.findByTaskIdOrderByCreatedAtAsc(taskId).stream()
                .map(c -> new TaskCommentResponse(c.getId(), c.getAuthorId(), c.getAuthorName(), c.getBody(), c.getCreatedAt()))
                .toList();
    }

    // ── Attachments ───────────────────────────────────────────────────────────
    // FIX: "no file attachments" gap — comments were text-only, with no way to
    // attach a document/screenshot to a task. Files go through FileStorageService
    // (currently LocalFileStorageService — see its Javadoc: this is a dev-stage
    // stand-in until a real object store is wired up, not production-durable yet).

    @Transactional
    public TaskAttachmentResponse addAttachment(TenantId tenantId, UUID taskId, MultipartFile file,
                                                UUID uploaderId, String uploaderName) {
        findTask(tenantId, taskId);
        if (file == null || file.isEmpty()) {
            throw new HandyFlowException("File is required", HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
        }
        long maxBytes = maxAttachmentSizeMb * 1024 * 1024;
        if (file.getSize() > maxBytes) {
            throw new HandyFlowException("File exceeds the " + maxAttachmentSizeMb + "MB limit",
                    HttpStatus.BAD_REQUEST, "FILE_TOO_LARGE");
        }
        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "file";
        String ext = originalName.contains(".")
                ? originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase()
                : "";
        if (BLOCKED_EXTENSIONS.contains(ext)) {
            throw new HandyFlowException("File type ." + ext + " is not allowed",
                    HttpStatus.BAD_REQUEST, "FILE_TYPE_BLOCKED");
        }

        try {
            String pathPrefix = "tasks/" + tenantId.getValue() + "/" + taskId;
            String storageKey = fileStorageService.store(pathPrefix, originalName, file.getContentType(), file.getBytes());
            TaskAttachment attachment = TaskAttachment.create(taskId, tenantId.getValue(), originalName,
                    file.getContentType(), file.getSize(), storageKey, uploaderId, uploaderName);
            attachmentRepo.save(attachment);
            return toAttachmentResponse(attachment);
        } catch (IOException e) {
            log.error("Failed to store attachment for task={}: {}", taskId, e.getMessage(), e);
            throw new HandyFlowException("Failed to store attachment", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
    }

    @Transactional(readOnly = true)
    public List<TaskAttachmentResponse> getAttachments(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        return attachmentRepo.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(this::toAttachmentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public DownloadedFile downloadAttachment(TenantId tenantId, UUID taskId, UUID attachmentId) {
        findTask(tenantId, taskId);
        TaskAttachment attachment = attachmentRepo.findByIdAndTaskId(attachmentId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId.toString()));
        try {
            byte[] content = fileStorageService.retrieve(attachment.getStorageKey());
            return new DownloadedFile(content, attachment.getFileName(), attachment.getContentType());
        } catch (IOException e) {
            log.error("Failed to retrieve attachment={} for task={}: {}", attachmentId, taskId, e.getMessage(), e);
            throw new HandyFlowException("Failed to retrieve attachment", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
    }

    @Transactional
    public void deleteAttachment(TenantId tenantId, UUID taskId, UUID attachmentId) {
        findTask(tenantId, taskId);
        TaskAttachment attachment = attachmentRepo.findByIdAndTaskId(attachmentId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId.toString()));
        try {
            fileStorageService.delete(attachment.getStorageKey());
        } catch (IOException e) {
            // Don't let a storage-layer hiccup block removing the DB row — an orphaned
            // blob on disk is a much smaller problem than an attachment the user can't
            // remove from the task at all.
            log.warn("Failed to delete stored file for attachment={} (storageKey={}): {} — deleting DB row anyway",
                    attachmentId, attachment.getStorageKey(), e.getMessage());
        }
        attachmentRepo.deleteById(attachmentId);
    }

    private TaskAttachmentResponse toAttachmentResponse(TaskAttachment a) {
        return new TaskAttachmentResponse(a.getId(), a.getFileName(), a.getContentType(), a.getSizeBytes(),
                a.getUploadedBy(), a.getUploadedByName(), a.getCreatedAt());
    }

    /** Carries downloaded bytes back to the controller alongside the metadata needed for response headers. */
    public record DownloadedFile(byte[] content, String fileName, String contentType) {
    }

    // ── Checklist items ───────────────────────────────────────────────────────
    // FIX: "no subtasks/checklists" gap — flat checkable line items under a task,
    // not a second tier of Kanban-tracked sub-tasks (see TaskChecklistItem's
    // class Javadoc for why that scope line was drawn there).

    @Transactional
    public TaskChecklistItemResponse addChecklistItem(TenantId tenantId, UUID taskId, String text) {
        return addChecklistItem(tenantId, taskId, new AddChecklistItemRequest(text), null);
    }

    @Transactional
    public TaskChecklistItemResponse addChecklistItem(TenantId tenantId, UUID taskId, AddChecklistItemRequest req, UUID actorId) {
        Task task = findTask(tenantId, taskId);
        String text = req.text();
        if (text == null || text.isBlank()) {
            throw new HandyFlowException("Checklist item text is required", HttpStatus.BAD_REQUEST, "TEXT_REQUIRED");
        }
        validateAssignee(tenantId, req.assigneeId());
        int sortOrder = checklistRepo.findByTaskIdOrderBySortOrderAsc(taskId).size();
        TaskChecklistItem item = TaskChecklistItem.create(taskId, tenantId.getValue(), text, sortOrder);
        item.setOwner(req.assigneeId(), req.dueDate(), false, false);
        checklistRepo.save(item);
        notifyItemAssignment(tenantId, task, item, actorId);
        return toChecklistItemResponse(item);
    }

    @Transactional(readOnly = true)
    public List<TaskChecklistItemResponse> getChecklistItems(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        return checklistRepo.findByTaskIdOrderBySortOrderAsc(taskId).stream()
                .map(this::toChecklistItemResponse)
                .toList();
    }

    @Transactional
    public TaskChecklistItemResponse toggleChecklistItem(TenantId tenantId, UUID taskId, UUID itemId, boolean completed) {
        return toggleChecklistItem(tenantId, taskId, itemId, completed, true, null);
    }

    @Transactional
    public TaskChecklistItemResponse toggleChecklistItem(TenantId tenantId, UUID taskId, UUID itemId, boolean completed,
                                                         boolean canManage, UUID userId) {
        Task task = findTask(tenantId, taskId);
        TaskChecklistItem item = checklistRepo.findByIdAndTaskId(itemId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Checklist item", itemId.toString()));
        if (!TasksAccessRules.mayTickItem(canManage, userId, task.getAssigneeId(), task.getCreatedBy(), item.getAssigneeId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You can only do this on tasks or checklist items assigned to you, or tasks created by you");
        }
        item.setCompleted(completed);
        checklistRepo.save(item);
        return toChecklistItemResponse(item);
    }

    @Transactional
    public TaskChecklistItemResponse updateChecklistItemText(TenantId tenantId, UUID taskId, UUID itemId, String text) {
        return updateChecklistItem(tenantId, taskId, itemId, new UpdateChecklistItemRequest(text), null);
    }

    @Transactional
    public TaskChecklistItemResponse updateChecklistItem(TenantId tenantId, UUID taskId, UUID itemId, UpdateChecklistItemRequest req, UUID actorId) {
        Task task = findTask(tenantId, taskId);
        TaskChecklistItem item = checklistRepo.findByIdAndTaskId(itemId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Checklist item", itemId.toString()));
        validateAssignee(tenantId, req.assigneeId());
        UUID before = item.getAssigneeId();
        item.updateText(req.text());
        item.setOwner(req.assigneeId(), req.dueDate(), req.clearAssignee(), req.clearDueDate());
        checklistRepo.save(item);
        if (item.getAssigneeId() != null && !item.getAssigneeId().equals(before)) notifyItemAssignment(tenantId, task, item, actorId);
        return toChecklistItemResponse(item);
    }

    /** Tells the person a checklist item was given to. Skipped when there is no owner or they gave it to themselves. */
    private void notifyItemAssignment(TenantId tenantId, Task task, TaskChecklistItem item, UUID actorId) {
        if (item.getAssigneeId() == null || item.getAssigneeId().equals(actorId)) return;
        Recipient recipient = resolveRecipient(tenantId, item.getAssigneeId());
        if (recipient == null) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.TASK_ASSIGNED)
                .title("Checklist item assigned to you: " + item.getText())
                .message((actorId == null ? "Someone" : resolveUserName(actorId)) + " gave you \"" + item.getText() + "\" on the task \""
                        + task.getTitle() + "\"" + (item.getDueDate() != null ? " — due " + item.getDueDate() : "") + ".")
                .actionUrl("/tasks?board=" + task.getBoardId() + "&task=" + task.getId())
                .sourceModule("tasks")
                .sourceEntityId(task.getId().toString())
                .recipient(recipient)
                .build());
    }

    @Transactional
    public void deleteChecklistItem(TenantId tenantId, UUID taskId, UUID itemId) {
        findTask(tenantId, taskId);
        TaskChecklistItem item = checklistRepo.findByIdAndTaskId(itemId, taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Checklist item", itemId.toString()));
        checklistRepo.delete(item);
    }

    private TaskChecklistItemResponse toChecklistItemResponse(TaskChecklistItem i) {
        return new TaskChecklistItemResponse(i.getId(), i.getText(), i.isCompleted(), i.getSortOrder(),
                i.getCreatedAt(), i.getCompletedAt(), i.getAssigneeId(),
                i.getAssigneeId() == null ? null : resolveUserName(i.getAssigneeId()),
                i.getDueDate(), TasksChecklistRules.isOverdue(i.getDueDate(), i.isCompleted(), Task.today()));
    }

    // ── Time logging ──────────────────────────────────────────────────────────

    @Transactional
    public TimeLogResponse logTime(TenantId tenantId, UUID taskId,
                                   LogTimeRequest req, UUID userId, String userName) {
        findTask(tenantId, taskId);
        LocalDate logDate = req.loggedDate() != null ? req.loggedDate() : Task.today();
        TaskTimeLog entry = TaskTimeLog.create(taskId, tenantId.getValue(),
                userId, userName, req.hours(), req.description(), logDate);
        timeLogRepo.save(entry);
        recordActivity(tenantId, taskId, userId, userName, TasksActivityRules.TIME_LOGGED,
                TasksActivityRules.timeLogged(entry.getHours(), entry.getLoggedDate(), entry.getDescription()));
        return toTimeLogResponse(entry);
    }

    /** Edits a time entry. A manager may edit any; anyone else only their own. The change is written to the task history. */
    @Transactional
    public TimeLogResponse updateTimeLog(TenantId tenantId, UUID taskId, UUID logId, LogTimeRequest req,
                                         boolean canManage, UUID userId, String userName) {
        findTask(tenantId, taskId);
        TaskTimeLog entry = findTimeLog(tenantId, taskId, logId);
        requireMayChangeTimeEntry(canManage, userId, entry);
        BigDecimal oldHours = entry.getHours();
        LocalDate oldDate = entry.getLoggedDate();
        String oldNote = entry.getDescription();
        entry.update(req.hours(), req.description(), req.loggedDate());
        timeLogRepo.save(entry);
        recordActivity(tenantId, taskId, userId, userName, TasksActivityRules.TIME_EDITED,
                TasksActivityRules.timeEdited(oldHours, entry.getHours(), oldDate, entry.getLoggedDate(),
                        oldNote, entry.getDescription(), entry.getUserName()));
        return toTimeLogResponse(entry);
    }

    /** Deletes a time entry. The task history keeps what it said. */
    @Transactional
    public void deleteTimeLog(TenantId tenantId, UUID taskId, UUID logId, boolean canManage, UUID userId, String userName) {
        findTask(tenantId, taskId);
        TaskTimeLog entry = findTimeLog(tenantId, taskId, logId);
        requireMayChangeTimeEntry(canManage, userId, entry);
        recordActivity(tenantId, taskId, userId, userName, TasksActivityRules.TIME_DELETED,
                TasksActivityRules.timeDeleted(entry.getHours(), entry.getLoggedDate(), entry.getDescription(), entry.getUserName()));
        timeLogRepo.delete(entry);
    }

    @Transactional(readOnly = true)
    public List<TaskActivityResponse> getActivity(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        return jdbc.query(
                "SELECT id, actor_id, actor_name, kind, detail, created_at FROM task_activity " +
                        "WHERE task_id = ? AND tenant_id = ? ORDER BY created_at DESC, id LIMIT 200",
                (rs, n) -> new TaskActivityResponse(
                        UUID.fromString(rs.getString("id")),
                        rs.getString("actor_id") == null ? null : UUID.fromString(rs.getString("actor_id")),
                        rs.getString("actor_name"), rs.getString("kind"), rs.getString("detail"),
                        rs.getTimestamp("created_at").toInstant()),
                taskId, tenantId.getValue());
    }

    private TaskTimeLog findTimeLog(TenantId tenantId, UUID taskId, UUID logId) {
        return timeLogRepo.findById(logId)
                .filter(l -> l.getTaskId().equals(taskId) && l.getTenantId().equals(tenantId.getValue()))
                .orElseThrow(() -> new ResourceNotFoundException("Time entry", logId.toString()));
    }

    private void requireMayChangeTimeEntry(boolean canManage, UUID userId, TaskTimeLog entry) {
        if (!TasksActivityRules.mayChangeTimeEntry(canManage, userId, entry.getUserId())) {
            throw new org.springframework.security.access.AccessDeniedException("You can only change time entries you logged yourself");
        }
    }

    /** Like recordActivity, looking up the actor's name. With no known actor the line is credited to "System". */
    private void recordActivityBy(TenantId tenantId, UUID taskId, UUID actorId, String kind, String detail) {
        recordActivity(tenantId, taskId, actorId, actorId == null ? "System" : resolveUserName(actorId), kind, detail);
    }

    /** One history line per thing an edit changed: assignee, due date, priority and link type. */
    private void recordUpdateActivity(TenantId tenantId, Task task, UUID actorId, UUID previousAssignee,
                                      java.time.LocalDate previousDue, String previousPriority, String previousLinkType) {
        UUID taskId = task.getId();
        if (!java.util.Objects.equals(previousAssignee, task.getAssigneeId())) {
            if (task.getAssigneeId() == null) {
                recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.TASK_UNASSIGNED,
                        TasksActivityRules.unassigned(resolveUserName(previousAssignee)));
            } else {
                recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.TASK_ASSIGNED,
                        TasksActivityRules.assigned(resolveUserName(task.getAssigneeId())));
            }
        }
        if (!java.util.Objects.equals(previousDue, task.getDueDate())) {
            recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.DUE_DATE_CHANGED,
                    TasksActivityRules.dueChanged(previousDue, task.getDueDate()));
        }
        if (!java.util.Objects.equals(previousPriority, task.getPriority())) {
            recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.PRIORITY_CHANGED,
                    TasksActivityRules.priorityChanged(previousPriority, task.getPriority()));
        }
        if (!java.util.Objects.equals(previousLinkType, task.getLinkedEntityType())) {
            recordActivityBy(tenantId, taskId, actorId, TasksActivityRules.LINK_CHANGED,
                    TasksActivityRules.linkChanged(previousLinkType, task.getLinkedEntityType()));
        }
    }

    /** Adds one line to the task history. Lines are only ever added. */
    private void recordActivity(TenantId tenantId, UUID taskId, UUID actorId, String actorName, String kind, String detail) {
        jdbc.update("INSERT INTO task_activity (id, tenant_id, task_id, actor_id, actor_name, kind, detail) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantId.getValue(), taskId, actorId, actorName == null ? "Team Member" : actorName, kind, detail);
    }

    @Transactional(readOnly = true)
    public List<TimeLogResponse> getTimeLogs(TenantId tenantId, UUID taskId) {
        findTask(tenantId, taskId);
        return timeLogRepo.findByTaskIdOrderByLoggedDateDesc(taskId)
                .stream().map(this::toTimeLogResponse).toList();
    }

    // ── User resolution ───────────────────────────────────────────────────────

    public String resolveUserName(UUID userId) {
        if (userId == null) return "Team Member";
        try {
            String name = jdbc.queryForObject(
                    "SELECT first_name || ' ' || last_name FROM users WHERE id = ?", String.class, userId);
            return name != null ? name : "Team Member";
        } catch (Exception e) { return "Team Member"; }
    }

    /**
     * FIX: backs the assignee picker. Tasks were previously created with a free-text
     * assigneeName that never resolved to a real assigneeId, silently breaking
     * getMyTasks()/findMyTasks() for anyone whose typed name didn't match a real account.
     * This gives the frontend a real list of {id, name} to bind the picker to instead.
     */
    @Transactional(readOnly = true)
    public List<UserOptionResponse> getAssignableUsers(TenantId tenantId) {
        return jdbc.query(
                "SELECT id, first_name || ' ' || last_name AS name FROM users " +
                        "WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY first_name, last_name",
                (rs, rowNum) -> new UserOptionResponse(
                        UUID.fromString(rs.getString("id")), rs.getString("name")),
                tenantId.getValue());
    }

    // ── Notifications ────────────────────────────────────────────────────────

    /**
     * FIX: previously ran its own jdbc query directly, annotated
     * @Transactional(readOnly = true) — but called only via self-invocation
     * from notifyAssignment()/notifyComment() below, where that annotation
     * is silently ignored (Spring's proxy never sees a call through `this`).
     * A failed lookup there would poison whatever transaction was already
     * open on the calling create/update method — the exact failure mode
     * that surfaced as a Postgres 25P02 in Expenses' approveClaim(). Also
     * had no tenant_id scoping at all. Now delegates to a genuinely
     * separate bean (UserRecipientResolver, REQUIRES_NEW, tenant-scoped)
     * so a failure here is isolated and this class no longer runs the
     * query itself.
     */
    public Recipient resolveRecipient(TenantId tenantId, UUID userId) {
        return userRecipientResolver.resolveUser(tenantId, userId).orElse(null);
    }

    /** Fires TASK_ASSIGNED — skipped if unassigned, or if the actor assigned it to themselves. */
    private void notifyAssignment(TenantId tenantId, Task task, UUID actorId) {
        if (task.getAssigneeId() == null || task.getAssigneeId().equals(actorId)) return;
        Recipient recipient = resolveRecipient(tenantId, task.getAssigneeId());
        if (recipient == null) return;

        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.TASK_ASSIGNED)
                .title("Task assigned to you: " + task.getTitle())
                .message((resolveUserName(actorId)) + " assigned you a task: \"" + task.getTitle() + "\""
                        + (task.getDueDate() != null ? " — due " + task.getDueDate() : "") + ".")
                .actionUrl("/tasks?board=" + task.getBoardId() + "&task=" + task.getId())
                .sourceModule("tasks")
                .sourceEntityId(task.getId().toString())
                .recipient(recipient)
                .build());
    }

    /**
     * Tells people about a comment: anyone it mentions, then the assignee, the creator and the watchers. Never the commenter, never
     * twice, and never someone who cannot see the task's board.
     */
    private void notifyComment(TenantId tenantId, Task task, UUID authorId, String authorName, List<UUID> mentionIds) {
        List<UUID> watchers = jdbc.query("SELECT user_id FROM task_watchers WHERE task_id = ?",
                (rs, n) -> UUID.fromString(rs.getString("user_id")), task.getId());
        List<UUID> mentioned = activeUsersAmong(tenantId, mentionIds);
        Set<UUID> candidates = new java.util.LinkedHashSet<>(mentioned);
        candidates.addAll(watchers);
        if (task.getAssigneeId() != null) candidates.add(task.getAssigneeId());
        if (task.getCreatedBy() != null) candidates.add(task.getCreatedBy());
        Set<UUID> seen = usersWhoMaySee(task.getBoardId(), candidates);
        TasksNotifyRules.CommentAudience audience = TasksNotifyRules.commentAudience(
                task.getAssigneeId(), task.getCreatedBy(), authorId, watchers, mentioned, seen::contains);
        for (UUID userId : audience.mentioned()) {
            sendCommentNotice(tenantId, task, userId, authorName + " mentioned you on: " + task.getTitle(),
                    authorName + " mentioned you in a comment on \"" + task.getTitle() + "\".");
        }
        for (UUID userId : audience.others()) {
            sendCommentNotice(tenantId, task, userId, authorName + " commented on: " + task.getTitle(),
                    authorName + " commented on \"" + task.getTitle() + "\".");
        }
    }

    private void sendCommentNotice(TenantId tenantId, Task task, UUID userId, String title, String message) {
        Recipient recipient = resolveRecipient(tenantId, userId);
        if (recipient == null) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.TASK_COMMENT_ADDED)
                .title(title)
                .message(message)
                .actionUrl("/tasks?board=" + task.getBoardId() + "&task=" + task.getId())
                .sourceModule("tasks")
                .sourceEntityId(task.getId().toString())
                .recipient(recipient)
                .build());
    }

    // ── Company settings and the daily digest ───────────────────────────────

    @Transactional(readOnly = true)
    public TaskSettingsResponse getSettings(TenantId tenantId) {
        List<Boolean> rows = jdbc.query("SELECT daily_digest FROM task_settings WHERE tenant_id = ?",
                (rs, n) -> rs.getBoolean("daily_digest"), tenantId.getValue());
        return new TaskSettingsResponse(!rows.isEmpty() && rows.get(0));
    }

    @Transactional
    public TaskSettingsResponse updateSettings(TenantId tenantId, UpdateTaskSettingsRequest req, UUID actorId) {
        boolean on = Boolean.TRUE.equals(req.dailyDigest());
        jdbc.update("INSERT INTO task_settings (tenant_id, daily_digest, updated_at, updated_by) VALUES (?, ?, NOW(), ?) " +
                        "ON CONFLICT (tenant_id) DO UPDATE SET daily_digest = EXCLUDED.daily_digest, updated_at = NOW(), updated_by = EXCLUDED.updated_by",
                tenantId.getValue(), on, actorId);
        return new TaskSettingsResponse(on);
    }

    /** Companies that have turned the daily digest on. Their tasks are left out of the one-message-per-task sweeps. */
    @Transactional(readOnly = true)
    public Set<UUID> digestTenantIds() {
        return new java.util.HashSet<>(jdbc.query("SELECT tenant_id FROM task_settings WHERE daily_digest = true",
                (rs, n) -> UUID.fromString(rs.getString("tenant_id"))));
    }

    /**
     * Each assignee's open tasks that are due within the digest window or overdue, in one company. A task on a members-only board is
     * listed only for a member, so a title never reaches someone who cannot open the board.
     */
    @Transactional(readOnly = true)
    public Map<UUID, List<TasksDigestRules.Item>> digestItems(UUID tenantId, LocalDate today) {
        Map<UUID, List<TasksDigestRules.Item>> out = new java.util.LinkedHashMap<>();
        jdbc.query("SELECT t.assignee_id, t.id, t.board_id, t.title, t.due_date FROM tasks t " +
                        "JOIN task_boards b ON b.id = t.board_id AND b.archived = false " +
                        "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.assignee_id IS NOT NULL AND t.due_date IS NOT NULL " +
                        "AND t.due_date <= ? AND t.status NOT IN ('DONE','CANCELLED') " +
                        "AND (b.visibility = 'COMPANY' OR EXISTS (SELECT 1 FROM task_board_members m " +
                        "WHERE m.board_id = b.id AND m.user_id = t.assignee_id)) " +
                        "ORDER BY t.due_date, t.title",
                rs -> {
                    UUID assignee = UUID.fromString(rs.getString("assignee_id"));
                    out.computeIfAbsent(assignee, k -> new ArrayList<>()).add(new TasksDigestRules.Item(
                            UUID.fromString(rs.getString("id")), UUID.fromString(rs.getString("board_id")),
                            rs.getString("title"), rs.getDate("due_date").toLocalDate()));
                },
                tenantId, today.plusDays(TasksDigestRules.LOOK_AHEAD_DAYS));
        return out;
    }

    /** Of these ids, the ones that are active users of this company (people picked for a mention). */
    private List<UUID> activeUsersAmong(TenantId tenantId, List<UUID> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        List<UUID> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) return List.of();
        String marks = String.join(",", java.util.Collections.nCopies(distinct.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        args.addAll(distinct);
        Set<UUID> ok = new java.util.HashSet<>();
        jdbc.query("SELECT id FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND id IN (" + marks + ")",
                rs -> { ok.add(UUID.fromString(rs.getString("id"))); }, args.toArray());
        return distinct.stream().filter(ok::contains).toList();
    }

    /** Of these people, the ones who may see the board: all of them on a company board, only its members on a members-only board. */
    private Set<UUID> usersWhoMaySee(UUID boardId, Set<UUID> candidates) {
        if (candidates.isEmpty() || !TasksBoardAccessRules.isMembersOnly(boardVisibility(boardId))) return candidates;
        Set<UUID> members = new java.util.HashSet<>();
        jdbc.query("SELECT user_id FROM task_board_members WHERE board_id = ?", rs -> { members.add(UUID.fromString(rs.getString("user_id"))); }, boardId);
        Set<UUID> out = new java.util.HashSet<>(candidates);
        out.retainAll(members);
        return out;
    }

    // ── Watchers ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public TaskWatchersResponse getWatchers(TenantId tenantId, UUID taskId, UUID userId) {
        findTask(tenantId, taskId);
        List<UserOptionResponse> watchers = jdbc.query(
                "SELECT u.id, u.first_name || ' ' || u.last_name AS name FROM task_watchers w JOIN users u ON u.id = w.user_id " +
                        "WHERE w.task_id = ? ORDER BY u.first_name, u.last_name",
                (rs, n) -> new UserOptionResponse(UUID.fromString(rs.getString("id")), rs.getString("name")), taskId);
        boolean watching = userId != null && watchers.stream().anyMatch(w -> w.id().equals(userId));
        return new TaskWatchersResponse(watching, watchers);
    }

    /** Follow a task as yourself. Following twice does nothing. You must be able to see the task. */
    @Transactional
    public TaskWatchersResponse watch(TenantId tenantId, UUID taskId, UUID userId) {
        findTask(tenantId, taskId);
        jdbc.update("INSERT INTO task_watchers (task_id, user_id, tenant_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
                taskId, userId, tenantId.getValue());
        return getWatchers(tenantId, taskId, userId);
    }

    @Transactional
    public TaskWatchersResponse unwatch(TenantId tenantId, UUID taskId, UUID userId) {
        findTask(tenantId, taskId);
        jdbc.update("DELETE FROM task_watchers WHERE task_id = ? AND user_id = ?", taskId, userId);
        return getWatchers(tenantId, taskId, userId);
    }

    // ── Saved filters ───────────────────────────────────────────────────────

    /** The filters this person saved for a board. Only their own; you must be able to open the board. */
    @Transactional(readOnly = true)
    public List<SavedFilterResponse> getSavedFilters(TenantId tenantId, UUID boardId, UUID userId) {
        findBoard(tenantId, boardId);
        return jdbc.query("SELECT id, name, filters FROM task_saved_filters WHERE tenant_id = ? AND board_id = ? AND user_id = ? ORDER BY lower(name)",
                (rs, n) -> new SavedFilterResponse(UUID.fromString(rs.getString("id")), rs.getString("name"), rs.getString("filters")),
                tenantId.getValue(), boardId, userId);
    }

    /** Saves a named set of filters for this person. Saving under a name they already used replaces that one. */
    @Transactional
    public SavedFilterResponse saveFilter(TenantId tenantId, UUID boardId, UUID userId, SaveFilterRequest req) {
        findBoard(tenantId, boardId);
        String name;
        String filters;
        try {
            name = TasksSavedFilterRules.cleanName(req.name());
            filters = TasksSavedFilterRules.checkFilters(req.filters());
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_FILTER");
        }
        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM task_saved_filters WHERE tenant_id = ? AND board_id = ? AND user_id = ? AND lower(name) = lower(?)",
                Integer.class, tenantId.getValue(), boardId, userId, name);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM task_saved_filters WHERE tenant_id = ? AND board_id = ? AND user_id = ?",
                Integer.class, tenantId.getValue(), boardId, userId);
        if ((existing == null || existing == 0) && total != null && total >= TasksSavedFilterRules.MAX_PER_BOARD) {
            throw new HandyFlowException("You can save at most " + TasksSavedFilterRules.MAX_PER_BOARD + " views per board. Delete one first.",
                    HttpStatus.BAD_REQUEST, "TOO_MANY_FILTERS");
        }
        UUID id = jdbc.queryForObject("INSERT INTO task_saved_filters (tenant_id, board_id, user_id, name, filters) VALUES (?, ?, ?, ?, ?) " +
                        "ON CONFLICT (board_id, user_id, (lower(name))) DO UPDATE SET filters = EXCLUDED.filters, name = EXCLUDED.name RETURNING id",
                UUID.class, tenantId.getValue(), boardId, userId, name, filters);
        return new SavedFilterResponse(id, name, filters);
    }

    /** Removes one of this person's saved filters. Someone else's id changes nothing. */
    @Transactional
    public void deleteSavedFilter(TenantId tenantId, UUID boardId, UUID userId, UUID filterId) {
        findBoard(tenantId, boardId);
        jdbc.update("DELETE FROM task_saved_filters WHERE id = ? AND tenant_id = ? AND board_id = ? AND user_id = ?",
                filterId, tenantId.getValue(), boardId, userId);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private TaskBoard findBoard(TenantId tenantId, UUID boardId) {
        TaskBoard board = boardRepo.findByIdAndTenantId(boardId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Board", boardId.toString()));
        requireBoardVisible(tenantId, board.getId(), board.getVisibility(), () -> new ResourceNotFoundException("Board", boardId.toString()));
        return board;
    }

    /** Loads a column only if it belongs to this board AND this tenant (never a bare findById). */
    private TaskColumn findColumn(TenantId tenantId, UUID boardId, UUID columnId) {
        return columnRepo.findByIdAndBoardIdAndTenantId(columnId, boardId, tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("Column", columnId.toString()));
    }

    /** The assignee must be a user of THIS tenant. */
    private void validateAssignee(TenantId tenantId, UUID assigneeId) {
        if (assigneeId == null) return;
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ?",
                Integer.class, assigneeId, tenantId.getValue());
        if (n == null || n == 0) throw new HandyFlowException(
                "Assignee is not a user of this organisation", HttpStatus.BAD_REQUEST, "INVALID_ASSIGNEE");
    }

    /** Record types a task may link to (the set documented in V37); the tables behind them are in {@link TasksLinkRules}. */
    private static final Set<String> LINKABLE_TYPES = TasksLinkRules.types();

    /** A link must point at a record that exists in this company and is not deleted. Only checked when a type and id are both given. */
    private void requireLinkedRecord(TenantId tenantId, String type, UUID id) {
        if (type == null || id == null) return;
        List<Object> args = new ArrayList<>();
        for (int i = 0; i < TasksLinkRules.tablesFor(type).size(); i++) { args.add(id); args.add(tenantId.getValue()); }
        Boolean found = jdbc.queryForObject(TasksLinkRules.existsSql(type), Boolean.class, args.toArray());
        if (!Boolean.TRUE.equals(found)) throw new HandyFlowException(
                "The linked " + type.toLowerCase().replace('_', ' ') + " was not found",
                HttpStatus.BAD_REQUEST, "INVALID_LINK");
    }

    private void validateLinkType(String type) {
        if (type != null && !LINKABLE_TYPES.contains(type)) throw new HandyFlowException(
                "Unsupported link type: " + type, HttpStatus.BAD_REQUEST, "INVALID_LINK");
    }

    private Task findTask(TenantId tenantId, UUID taskId) {
        Task task = taskRepo.findByIdAndTenantId(taskId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId.toString()));
        if (viewerId() != null) {
            String visibility = boardVisibility(task.getBoardId());
            requireBoardVisible(tenantId, task.getBoardId(), visibility, () -> new ResourceNotFoundException("Task", taskId.toString()));
        }
        return task;
    }

    // ── Board access (members-only boards) ────────────────────────────────────

    /** Stands in for a read-only support session: no real user, so never a member and never an administrator. */
    private static final UUID SUPPORT_VIEWER = new UUID(0L, 0L);

    /** The signed-in user; null when no request is running (a scheduled job), in which case access is not checked. */
    private UUID viewerId() {
        try {
            return TenantContext.getCurrentUserId();
        } catch (IllegalStateException e) {
            return TenantContext.isImpersonation() ? SUPPORT_VIEWER : null;
        }
    }

    private boolean viewerIsTasksAdmin(UUID viewer) {
        if (SUPPORT_VIEWER.equals(viewer)) return false;
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "TASKS_ADMIN".equals(a.getAuthority()));
    }

    private String boardVisibility(UUID boardId) {
        try {
            String v = jdbc.queryForObject("SELECT visibility FROM task_boards WHERE id = ?", String.class, boardId);
            return v == null ? TasksBoardAccessRules.COMPANY : v;
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            return TasksBoardAccessRules.COMPANY;
        }
    }

    private boolean isBoardMember(UUID boardId, UUID userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM task_board_members WHERE board_id = ? AND user_id = ?", Integer.class, boardId, userId);
        return n != null && n > 0;
    }

    /**
     * Refuses (as "not found") a board the viewer may not open. An administrator who is not a member gets in, and that is recorded
     * (at most once every 30 minutes per person and board).
     */
    private void requireBoardVisible(TenantId tenantId, UUID boardId, String visibility, java.util.function.Supplier<RuntimeException> refusal) {
        UUID viewer = viewerId();
        if (viewer == null || !TasksBoardAccessRules.isMembersOnly(visibility)) return;
        boolean member = !SUPPORT_VIEWER.equals(viewer) && isBoardMember(boardId, viewer);
        boolean admin = viewerIsTasksAdmin(viewer);
        if (!TasksBoardAccessRules.mayOpen(visibility, member, admin)) throw refusal.get();
        if (TasksBoardAccessRules.isAdminOnlyAccess(visibility, member, admin)) {
            jdbc.update("INSERT INTO task_board_audit (id, tenant_id, board_id, user_id, user_name, kind, detail) " +
                            "SELECT ?, ?, ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM task_board_audit " +
                            "WHERE board_id = ? AND user_id = ? AND kind = ? AND created_at > NOW() - INTERVAL '30 minutes')",
                    UUID.randomUUID(), tenantId.getValue(), boardId, viewer, resolveUserName(viewer),
                    TasksBoardAccessRules.ADMIN_OPENED, "Opened as an administrator, not a member",
                    boardId, viewer, TasksBoardAccessRules.ADMIN_OPENED);
        }
    }

    /** Boards in this company the viewer may not open: members-only boards they are not a member of. Empty for an administrator. */
    private Set<UUID> hiddenBoardIds(TenantId tenantId) {
        UUID viewer = viewerId();
        if (viewer == null || viewerIsTasksAdmin(viewer)) return Set.of();
        Set<UUID> hidden = new java.util.HashSet<>();
        jdbc.query("SELECT b.id FROM task_boards b WHERE b.tenant_id = ? AND b.visibility = 'MEMBERS' " +
                        "AND NOT EXISTS (SELECT 1 FROM task_board_members m WHERE m.board_id = b.id AND m.user_id = ?)",
                rs -> { hidden.add(UUID.fromString(rs.getString("id"))); }, tenantId.getValue(), viewer);
        return hidden;
    }

    private BoardResponse toBoardResponse(TaskBoard b, boolean includeTasks) {
        List<ColumnResponse> columns = columnRepo.findByBoardIdOrderBySortOrderAsc(b.getId()).stream()
                .map(col -> {
                    List<TaskResponse> tasks = includeTasks
                            ? toTaskResponses(taskRepo.findByColumnIdAndDeletedAtIsNullOrderBySortOrderAsc(col.getId()))
                            : null;
                    return toColumnResponse(col, tasks);
                }).toList();
        return new BoardResponse(b.getId(), b.getName(), b.getDescription(),
                b.getColor(), b.isDefault(), b.isArchived(), columns, b.getCreatedAt(), b.getVisibility());
    }

    private ColumnResponse toColumnResponse(TaskColumn c, List<TaskResponse> tasks) {
        return new ColumnResponse(c.getId(), c.getName(), c.getColor(), c.getSortOrder(), c.isDoneColumn(),
                c.getCategory().name(), tasks);
    }

    /** Names for a list of ids in one query. An id with no user is simply absent (callers fall back to "Team Member"). */
    private Map<UUID, String> userNames(java.util.Collection<UUID> ids) {
        List<UUID> distinct = ids.stream().distinct().toList();
        Map<UUID, String> names = new HashMap<>();
        for (int from = 0; from < distinct.size(); from += 500) {
            List<UUID> chunk = distinct.subList(from, Math.min(from + 500, distinct.size()));
            String marks = String.join(",", java.util.Collections.nCopies(chunk.size(), "?"));
            jdbc.query("SELECT id, first_name || ' ' || last_name AS name FROM users WHERE id IN (" + marks + ")",
                    rs -> { names.put(UUID.fromString(rs.getString("id")), rs.getString("name")); }, chunk.toArray());
        }
        return names;
    }

    /** Column names for a list of ids in one query. */
    private Map<UUID, String> columnNamesById(java.util.Collection<UUID> ids) {
        List<UUID> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, String> names = new HashMap<>();
        for (int from = 0; from < distinct.size(); from += 500) {
            List<UUID> chunk = distinct.subList(from, Math.min(from + 500, distinct.size()));
            String marks = String.join(",", java.util.Collections.nCopies(chunk.size(), "?"));
            jdbc.query("SELECT id, name FROM task_columns WHERE id IN (" + marks + ")",
                    rs -> { names.put(UUID.fromString(rs.getString("id")), rs.getString("name")); }, chunk.toArray());
        }
        return names;
    }

    /**
     * Maps a list of tasks with a fixed number of queries, however long the list is. The same card as toTaskResponse(t, false):
     * the lists used to cost five queries per task.
     */
    private List<Task> withoutHiddenBoards(TenantId tenantId, List<Task> tasks) {
        Set<UUID> hidden = hiddenBoardIds(tenantId);
        return hidden.isEmpty() ? tasks : tasks.stream().filter(t -> !hidden.contains(t.getBoardId())).toList();
    }

    private List<TaskResponse> toTaskResponses(List<Task> tasks) {
        if (tasks.isEmpty()) return List.of();
        List<UUID> ids = tasks.stream().map(Task::getId).toList();
        Map<UUID, String> columnNames = columnNamesById(tasks.stream().map(Task::getColumnId).toList());
        Map<UUID, String> userNames = userNames(tasks.stream().map(Task::getAssigneeId).filter(java.util.Objects::nonNull).toList());
        Map<UUID, Integer> commentCounts = commentRepo.countByTaskIds(ids);
        Map<UUID, BigDecimal> loggedHours = timeLogRepo.sumHoursByTaskIds(ids);
        Map<UUID, TaskChecklistItemRepository.ChecklistProgress> progress = checklistRepo.countProgressByTaskIds(ids);
        Map<UUID, List<String>> tagsByTask = tagsByTaskIds(ids);
        Map<UUID, TaskRecurrence> repeats = recurrenceByTaskIds(ids);
        return tasks.stream()
                .map(t -> toTaskResponseBatched(t, columnNames, userNames, commentCounts, loggedHours, progress, tagsByTask, repeats))
                .toList();
    }

    /**
     * Batch-efficient mapper — resolves column names and counts from pre-loaded maps.
     * Used in getBoardTasks() to avoid N+1 queries per card.
     */
    private TaskResponse toTaskResponseBatched(Task t,
                                               Map<UUID, String> columnNames,
                                               Map<UUID, String> userNames,
                                               Map<UUID, Integer> commentCounts,
                                               Map<UUID, BigDecimal> loggedHoursMap,
                                               Map<UUID, TaskChecklistItemRepository.ChecklistProgress> checklistProgressMap,
                                               Map<UUID, List<String>> tagsByTask,
                                               Map<UUID, TaskRecurrence> repeats) {
        String     columnName   = columnNames.getOrDefault(t.getColumnId(), null);
        String     assigneeName = t.getAssigneeId() == null ? null : userNames.getOrDefault(t.getAssigneeId(), "Team Member");
        BigDecimal logged       = loggedHoursMap.getOrDefault(t.getId(), BigDecimal.ZERO);
        int        commentCount = commentCounts.getOrDefault(t.getId(), 0);
        TaskChecklistItemRepository.ChecklistProgress checklist = checklistProgressMap
                .getOrDefault(t.getId(), new TaskChecklistItemRepository.ChecklistProgress(0, 0));
        return new TaskResponse(
                t.getId(), t.getBoardId(), t.getColumnId(), columnName,
                t.getTitle(), t.getDescription(), t.getPriority(), t.getStatus(),
                t.getAssigneeId(), assigneeName, t.getDueDate(), t.isOverdue(),
                t.getEstimatedHours(), logged, t.getSortOrder(),
                t.getLinkedEntityType(), t.getLinkedEntityId(),
                commentCount, checklist.total(), checklist.completed(),
                List.of(), t.getCreatedAt(), t.getUpdatedAt(), t.getCompletedAt(),
                tagsByTask.getOrDefault(t.getId(), List.of()),
                repeats.containsKey(t.getId()) ? repeats.get(t.getId()).unit() : null,
                repeats.containsKey(t.getId()) ? repeats.get(t.getId()).every() : null);
    }

    /**
     * Single-task mapper with optional comments inclusion.
     * Used for task detail, create, update, move — not for board list loads.
     */
    private TaskResponse toTaskResponse(Task t, boolean includeComments) {
        String     columnName   = fetchColumnName(t.getColumnId());
        String     assigneeName = t.getAssigneeId() == null ? null : resolveUserName(t.getAssigneeId());
        BigDecimal logged       = timeLogRepo.sumHoursByTask(t.getId());
        int        commentCount = commentRepo.countByTask(t.getId());
        TaskChecklistItemRepository.ChecklistProgress checklist = checklistRepo
                .countProgressByTaskIds(List.of(t.getId()))
                .getOrDefault(t.getId(), new TaskChecklistItemRepository.ChecklistProgress(0, 0));

        List<TaskCommentResponse> comments = includeComments
                ? commentRepo.findByTaskIdOrderByCreatedAtAsc(t.getId()).stream()
                .map(c -> new TaskCommentResponse(c.getId(), c.getAuthorId(), c.getAuthorName(), c.getBody(), c.getCreatedAt()))
                .toList()
                : List.of();

        return new TaskResponse(
                t.getId(), t.getBoardId(), t.getColumnId(), columnName,
                t.getTitle(), t.getDescription(), t.getPriority(), t.getStatus(),
                t.getAssigneeId(), assigneeName, t.getDueDate(), t.isOverdue(),
                t.getEstimatedHours(), logged, t.getSortOrder(),
                t.getLinkedEntityType(), t.getLinkedEntityId(),
                commentCount, checklist.total(), checklist.completed(),
                comments, t.getCreatedAt(), t.getUpdatedAt(), t.getCompletedAt(),
                tagsByTaskIds(List.of(t.getId())).getOrDefault(t.getId(), List.of()),
                recurrenceOf(t.getId()) == null ? null : recurrenceOf(t.getId()).unit(),
                recurrenceOf(t.getId()) == null ? null : recurrenceOf(t.getId()).every());
    }

    // ── Changing several tasks at once ──────────────────────────────────────

    /**
     * Applies one change to up to 100 tasks by running the ordinary single-task update or move on each, so every check, history line and
     * notice is the same as changing them one at a time. A task that cannot be changed (not found, on a board the person cannot open,
     * not valid for this change) is reported and the rest carry on.
     */
    @Transactional
    public BulkTaskResponse bulkChange(TenantId tenantId, BulkTaskRequest req, UUID actorId) {
        String problem = TasksBulkRules.problem(req);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_BULK");
        List<BulkTaskResponse.Failure> failed = new ArrayList<>();
        int changed = 0;
        for (UUID taskId : TasksBulkRules.distinctIds(req.taskIds())) {
            try {
                switch (req.action()) {
                    case TasksBulkRules.MOVE -> moveTask(tenantId, taskId, new MoveTaskRequest(req.columnId(), Integer.MAX_VALUE), actorId);
                    case TasksBulkRules.ADD_TAG -> {
                        List<String> merged = new ArrayList<>(tagsByTaskIds(List.of(taskId)).getOrDefault(taskId, List.of()));
                        merged.add(req.tag());
                        updateTask(tenantId, taskId, new UpdateTaskRequest(null, null, null, null, null, null, null, null, null,
                                false, false, false, false, false, merged), actorId);
                    }
                    default -> updateTask(tenantId, taskId, TasksBulkRules.toUpdate(req), actorId);
                }
                changed++;
            } catch (ResourceNotFoundException e) {
                // Caught first: it is a kind of HandyFlowException, so the broader catch below would otherwise hide it.
                failed.add(new BulkTaskResponse.Failure(taskId, "Task not found"));
            } catch (HandyFlowException e) {
                failed.add(new BulkTaskResponse.Failure(taskId, e.getMessage()));
            } catch (RuntimeException e) {
                log.warn("Bulk change failed for task={}: {}", taskId, e.toString());
                failed.add(new BulkTaskResponse.Failure(taskId, "Could not change this task"));
            }
        }
        return new BulkTaskResponse(changed, failed);
    }

    // ── Repeating tasks ─────────────────────────────────────────────────────

    /** How a task repeats, and whether its next copy has already been made. */
    private record TaskRecurrence(String unit, Integer every, boolean spawned) {}

    private TaskRecurrence recurrenceOf(UUID taskId) {
        List<TaskRecurrence> rows = jdbc.query(
                "SELECT recurrence_unit, recurrence_every, recurrence_spawned_at FROM tasks WHERE id = ? AND recurrence_unit IS NOT NULL",
                (rs, n) -> new TaskRecurrence(rs.getString("recurrence_unit"), (Integer) rs.getObject("recurrence_every"),
                        rs.getTimestamp("recurrence_spawned_at") != null), taskId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<UUID, TaskRecurrence> recurrenceByTaskIds(List<UUID> ids) {
        Map<UUID, TaskRecurrence> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        jdbc.query("SELECT id, recurrence_unit, recurrence_every, recurrence_spawned_at FROM tasks WHERE recurrence_unit IS NOT NULL AND id IN (" + marks + ")",
                rs -> {
                    out.put(UUID.fromString(rs.getString("id")), new TaskRecurrence(rs.getString("recurrence_unit"),
                            (Integer) rs.getObject("recurrence_every"), rs.getTimestamp("recurrence_spawned_at") != null));
                },
                ids.toArray());
        return out;
    }

    private void requireRecurrenceOk(String unit, Integer every, java.time.LocalDate dueDate) {
        String problem = TasksRecurrenceRules.problem(unit, every);
        if (problem == null && unit != null && dueDate == null) problem = "A repeating task needs a due date";
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_RECURRENCE");
    }

    /** Sets how the task repeats (null unit makes it stop). A changed setting lets the next completion make a copy again. */
    private void writeRecurrence(TenantId tenantId, UUID taskId, String unit, Integer every) {
        taskRepo.flush();
        jdbc.update("UPDATE tasks SET recurrence_unit = ?, recurrence_every = ?, recurrence_spawned_at = NULL WHERE id = ? AND tenant_id = ?",
                unit, every, taskId, tenantId.getValue());
    }

    /**
     * When a repeating task is completed, makes its next copy: same title, notes, priority, estimate, owner, link, tags and repeat setting,
     * due on the next date in the series, in the board's first list, with the checklist back to unticked (items keep their text and owner,
     * not their dates). Comments, time and files are not copied. Only once per task: re-opening and completing it again makes no second copy.
     */
    private void createNextCopy(TenantId tenantId, Task done, UUID actorId) {
        TaskRecurrence rec = recurrenceOf(done.getId());
        if (rec == null || rec.spawned()) return;
        java.time.LocalDate nextDue = TasksRecurrenceRules.nextDue(done.getDueDate(), rec.unit(), rec.every(), Task.today());
        if (nextDue == null) return;
        TaskColumn column = columnRepo.findFirstByBoardIdOrderBySortOrderAsc(done.getBoardId()).orElse(null);
        if (column == null) return;
        int sortOrder = taskRepo.findByColumnIdAndDeletedAtIsNullOrderBySortOrderAsc(column.getId()).stream()
                .mapToInt(Task::getSortOrder).max().orElse(-1) + 1;
        Task next = Task.create(tenantId, done.getBoardId(), column.getId(), done.getTitle(), done.getDescription(), done.getPriority(),
                done.getAssigneeId(), nextDue, done.getEstimatedHours(), sortOrder,
                done.getLinkedEntityType(), done.getLinkedEntityId(), done.getCreatedBy());
        next.applyCategory(column.getCategory());
        taskRepo.save(next);
        List<String> tags = tagsByTaskIds(List.of(done.getId())).getOrDefault(done.getId(), List.of());
        if (!tags.isEmpty()) writeTags(tenantId, next.getId(), tags);
        writeRecurrence(tenantId, next.getId(), rec.unit(), rec.every());
        int n = 0;
        for (TaskChecklistItem i : checklistRepo.findByTaskIdOrderBySortOrderAsc(done.getId())) {
            TaskChecklistItem copy = TaskChecklistItem.create(next.getId(), tenantId.getValue(), i.getText(), n++);
            copy.setOwner(i.getAssigneeId(), null, false, false);
            checklistRepo.save(copy);
        }
        jdbc.update("UPDATE tasks SET recurrence_spawned_at = NOW() WHERE id = ? AND tenant_id = ?", done.getId(), tenantId.getValue());
        recordActivityBy(tenantId, next.getId(), actorId, TasksActivityRules.TASK_CREATED, TasksActivityRules.created(next.getTitle()));
        recordActivityBy(tenantId, done.getId(), actorId, TasksActivityRules.NEXT_COPY_CREATED, TasksActivityRules.nextCopy(nextDue));
    }

    // ── Tags ────────────────────────────────────────────────────────────────

    private List<String> cleanTags(List<String> raw) {
        try {
            return TasksTagRules.normalise(raw);
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_TAGS");
        }
    }

    /** Replaces a task's tags. The task row is flushed first, so a task created in this same call is there to update. */
    private void writeTags(TenantId tenantId, UUID taskId, List<String> tags) {
        taskRepo.flush();
        jdbc.update(con -> {
            var ps = con.prepareStatement("UPDATE tasks SET tags = ? WHERE id = ? AND tenant_id = ?");
            ps.setArray(1, con.createArrayOf("text", tags.toArray()));
            ps.setObject(2, taskId);
            ps.setObject(3, tenantId.getValue());
            return ps;
        });
    }

    private Map<UUID, List<String>> tagsByTaskIds(List<UUID> ids) {
        Map<UUID, List<String>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        jdbc.query("SELECT id, tags FROM tasks WHERE tags IS NOT NULL AND id IN (" + marks + ")",
                rs -> {
                    java.sql.Array a = rs.getArray("tags");
                    if (a == null) return;
                    String[] vals = (String[]) a.getArray();
                    if (vals.length > 0) out.put(UUID.fromString(rs.getString("id")), List.of(vals));
                },
                ids.toArray());
        return out;
    }

    /** Every tag already in use in the company, for suggestions. Tags that only appear on boards the viewer cannot open are left out. */
    @Transactional(readOnly = true)
    public List<String> getTagOptions(TenantId tenantId) {
        Set<UUID> hidden = hiddenBoardIds(tenantId);
        java.util.TreeSet<String> out = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        jdbc.query("SELECT DISTINCT t.board_id, x.tag FROM tasks t, unnest(t.tags) AS x(tag) " +
                        "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.tags IS NOT NULL",
                rs -> {
                    if (!hidden.contains(UUID.fromString(rs.getString("board_id")))) out.add(rs.getString("tag"));
                },
                tenantId.getValue());
        return new ArrayList<>(out);
    }

    private String fetchColumnName(UUID columnId) {
        if (columnId == null) return null;
        try { return jdbc.queryForObject("SELECT name FROM task_columns WHERE id = ?", String.class, columnId); }
        catch (Exception e) { return null; }
    }

    private TimeLogResponse toTimeLogResponse(TaskTimeLog l) {
        return new TimeLogResponse(l.getId(), l.getUserId(), l.getUserName(),
                l.getHours(), l.getDescription(), l.getLoggedDate(), l.getCreatedAt());
    }
}