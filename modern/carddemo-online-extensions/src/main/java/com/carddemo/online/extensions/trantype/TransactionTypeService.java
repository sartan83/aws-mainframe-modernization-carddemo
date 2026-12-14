package com.carddemo.online.extensions.trantype;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionCategoryId;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Migration of COBOL {@code COTRTLIC.cbl} (Transaction Type List, map {@code COTRTLI},
 * transaction {@code CTLI}) and {@code COTRTUPC.cbl} (Transaction Type Maintenance,
 * map {@code COTRTUP}, transaction {@code CTTU}), backed by {@code trantype} and {@code trancatg}.
 */
@Service
public class TransactionTypeService {

    public static final int LIST_PAGE_SIZE = 7;
    public static final String SCREEN_LIST = "COTRTLI";
    public static final String SCREEN_MAINT = "COTRTUP";

    private static final Pattern ALPHANUMERIC_2 = Pattern.compile("^[A-Za-z0-9]{1,2}$");

    private final TransactionTypeRepository typeRepository;
    private final TransactionCategoryRepository categoryRepository;
    private final CardDemoClock clock;

    public TransactionTypeService(
            TransactionTypeRepository typeRepository,
            TransactionCategoryRepository categoryRepository,
            CardDemoClock clock) {
        this.typeRepository = typeRepository;
        this.categoryRepository = categoryRepository;
        this.clock = clock;
    }

    /**
     * Lists transaction types with optional code filter and wildcard description filter
     * ({@code *} -> wildcard, mirroring {@code COTRTLIC} DB2 LIKE cursor) and 7 rows per page.
     */
    public ScreenResponse listScreen(
            String typeFilter,
            String descFilter,
            int requestedPage,
            CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea.copy();
        Map<String, Object> fields = baseHeaderFields("CTLI", "COTRTLIC");

        String normType = typeFilter == null ? "" : typeFilter.trim();
        String normDesc = descFilter == null ? "" : descFilter.trim();
        fields.put("typeFilter", normType);
        fields.put("descFilter", normDesc);

        if (!normType.isEmpty() && !ALPHANUMERIC_2.matcher(normType).matches()) {
            fields.put("rows", List.of());
            fields.put("page", 0);
            fields.put("totalPages", 0);
            fields.put("hasPrevious", false);
            fields.put("hasNext", false);
            return ScreenResponse.builder(SCREEN_LIST)
                    .message("Transaction Type code must be 1-2 alphanumeric characters")
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        List<TransactionTypeEntity> all = new ArrayList<>(typeRepository.findAll());
        all.sort(Comparator.comparing(e -> e.getTranType() == null ? "" : e.getTranType()));

        List<TransactionTypeEntity> filtered = all.stream()
                .filter(e -> matchesType(e.getTranType(), normType))
                .filter(e -> matchesDescription(e.getTranTypeDesc(), normDesc))
                .toList();

        if (filtered.isEmpty()) {
            fields.put("rows", List.of());
            fields.put("page", 0);
            fields.put("totalPages", 0);
            fields.put("totalCount", 0);
            fields.put("hasPrevious", false);
            fields.put("hasNext", false);
            return ScreenResponse.builder(SCREEN_LIST)
                    .message("No records found for this search condition.")
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        int totalPages = (filtered.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE;
        String message = "Type U to update, D to delete any record";
        int page = requestedPage;
        if (page < 0) {
            page = 0;
            message = "Already at the first page";
        } else if (page >= totalPages) {
            page = totalPages - 1;
            message = "No more pages for these search conditions";
        }

        int from = page * LIST_PAGE_SIZE;
        int to = Math.min(from + LIST_PAGE_SIZE, filtered.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = from; i < to; i++) {
            TransactionTypeEntity entity = filtered.get(i);
            List<TransactionCategoryEntity> cats =
                    categoryRepository.findByTranTypeOrderByTranCatCdAsc(entity.getTranType());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tranType", entity.getTranType());
            row.put("tranTypeDesc", entity.getTranTypeDesc() == null ? "" : entity.getTranTypeDesc().trim());
            row.put("categoryCount", cats.size());
            rows.add(row);
        }

        fields.put("rows", rows);
        fields.put("page", page);
        fields.put("totalPages", totalPages);
        fields.put("totalCount", filtered.size());
        fields.put("hasPrevious", page > 0);
        fields.put("hasNext", page + 1 < totalPages);

        return ScreenResponse.builder(SCREEN_LIST)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .fields(fields)
                .build();
    }

    /**
     * Builds the {@code COTRTUP} maintenance screen for viewing/editing a transaction type.
     */
    public ScreenResponse getMaintenanceScreen(String tranType, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea.copy();
        Map<String, Object> fields = baseHeaderFields("CTTU", "COTRTUPC");

        if (tranType == null || tranType.isBlank()) {
            fields.put("tranType", "");
            fields.put("tranTypeDesc", "");
            fields.put("categories", List.of());
            fields.put("exists", false);
            return ScreenResponse.builder(SCREEN_MAINT)
                    .message("Enter Transaction Type code to lookup or add")
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        String code = tranType.trim();
        Optional<TransactionTypeEntity> found = typeRepository.findById(code);
        if (found.isEmpty()) {
            fields.put("tranType", code);
            fields.put("tranTypeDesc", "");
            fields.put("categories", List.of());
            fields.put("exists", false);
            return ScreenResponse.builder(SCREEN_MAINT)
                    .message("Transaction Type not found. Enter description and press Add to create.")
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        TransactionTypeEntity entity = found.get();
        List<TransactionCategoryEntity> categories = categoryRepository.findByTranTypeOrderByTranCatCdAsc(code);
        fields.put("tranType", entity.getTranType());
        fields.put("tranTypeDesc", entity.getTranTypeDesc() == null ? "" : entity.getTranTypeDesc().trim());
        fields.put("categories", categories);
        fields.put("exists", true);
        return ScreenResponse.builder(SCREEN_MAINT)
                .message("Modify description to update or press Delete")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .fields(fields)
                .build();
    }

    public Optional<TransactionTypeDetail> getByCode(String tranType) {
        if (tranType == null || tranType.isBlank()) {
            return Optional.empty();
        }
        String code = tranType.trim();
        return typeRepository.findById(code).map(entity -> new TransactionTypeDetail(
                entity.getTranType(),
                entity.getTranTypeDesc() == null ? "" : entity.getTranTypeDesc().trim(),
                categoryRepository.findByTranTypeOrderByTranCatCdAsc(code)));
    }

    @Transactional
    public OperationResult create(String tranType, String description) {
        String validationError = validateCodeAndDesc(tranType, description);
        if (validationError != null) {
            return new OperationResult(false, "VALIDATION", validationError, null);
        }
        String code = tranType.trim();
        String desc = description.trim();
        if (typeRepository.existsById(code)) {
            return new OperationResult(false, "DUPLICATE",
                    "Transaction Type " + code + " already exists.", null);
        }
        TransactionTypeEntity entity = new TransactionTypeEntity();
        entity.setTranType(code);
        entity.setTranTypeDesc(desc);
        TransactionTypeEntity saved = typeRepository.save(entity);
        return new OperationResult(true, "CREATED",
                "Transaction Type " + code + " added successfully.", saved);
    }

    @Transactional
    public OperationResult update(String tranType, String description) {
        String validationError = validateCodeAndDesc(tranType, description);
        if (validationError != null) {
            return new OperationResult(false, "VALIDATION", validationError, null);
        }
        String code = tranType.trim();
        String desc = description.trim();
        Optional<TransactionTypeEntity> existingOpt = typeRepository.findById(code);
        if (existingOpt.isEmpty()) {
            return new OperationResult(false, "NOT_FOUND",
                    "Transaction Type " + code + " not found.", null);
        }
        TransactionTypeEntity existing = existingOpt.get();
        String oldDesc = existing.getTranTypeDesc() == null ? "" : existing.getTranTypeDesc().trim();
        if (oldDesc.equals(desc)) {
            return new OperationResult(false, "NO_CHANGE",
                    "No change detected with respect to values fetched.", existing);
        }
        existing.setTranTypeDesc(desc);
        TransactionTypeEntity saved = typeRepository.save(existing);
        return new OperationResult(true, "UPDATED",
                "Transaction Type " + code + " updated successfully.", saved);
    }

    @Transactional
    public OperationResult delete(String tranType) {
        if (tranType == null || tranType.isBlank()) {
            return new OperationResult(false, "VALIDATION", "Transaction Type code is required.", null);
        }
        String code = tranType.trim();
        Optional<TransactionTypeEntity> existingOpt = typeRepository.findById(code);
        if (existingOpt.isEmpty()) {
            return new OperationResult(false, "NOT_FOUND",
                    "Transaction Type " + code + " not found.", null);
        }
        List<TransactionCategoryEntity> categories = categoryRepository.findByTranTypeOrderByTranCatCdAsc(code);
        if (!categories.isEmpty()) {
            return new OperationResult(false, "FK_RESTRICT",
                    "Cannot delete Transaction Type " + code + ": " + categories.size()
                            + " dependent category record(s) exist in trancatg.",
                    existingOpt.get());
        }
        typeRepository.deleteById(code);
        return new OperationResult(true, "DELETED",
                "Transaction Type " + code + " deleted successfully.", existingOpt.get());
    }

    public List<TransactionCategoryEntity> listCategories(String tranType) {
        if (tranType == null || tranType.isBlank()) {
            return List.of();
        }
        return categoryRepository.findByTranTypeOrderByTranCatCdAsc(tranType.trim());
    }

    @Transactional
    public CategoryOperationResult saveCategory(String tranType, Integer tranCatCd, String description) {
        if (tranType == null || tranType.isBlank() || !typeRepository.existsById(tranType.trim())) {
            return new CategoryOperationResult(false, "NOT_FOUND",
                    "Parent Transaction Type does not exist.", null);
        }
        if (tranCatCd == null || tranCatCd < 0 || tranCatCd > 9999) {
            return new CategoryOperationResult(false, "VALIDATION",
                    "Transaction Category code must be between 0 and 9999.", null);
        }
        if (description == null || description.isBlank() || description.trim().length() > 50) {
            return new CategoryOperationResult(false, "VALIDATION",
                    "Category description must be 1-50 characters.", null);
        }
        TransactionCategoryEntity entity = new TransactionCategoryEntity();
        entity.setTranType(tranType.trim());
        entity.setTranCatCd(tranCatCd);
        entity.setTranCatTypeDesc(description.trim());
        TransactionCategoryEntity saved = categoryRepository.save(entity);
        return new CategoryOperationResult(true, "SAVED",
                "Category " + tranCatCd + " saved for Transaction Type " + tranType.trim() + ".", saved);
    }

    @Transactional
    public CategoryOperationResult deleteCategory(String tranType, Integer tranCatCd) {
        if (tranType == null || tranType.isBlank() || tranCatCd == null) {
            return new CategoryOperationResult(false, "VALIDATION",
                    "Transaction Type and Category code are required.", null);
        }
        TransactionCategoryId id = new TransactionCategoryId(tranType.trim(), tranCatCd);
        Optional<TransactionCategoryEntity> existing = categoryRepository.findById(id);
        if (existing.isEmpty()) {
            return new CategoryOperationResult(false, "NOT_FOUND",
                    "Category " + tranCatCd + " not found for Transaction Type " + tranType.trim() + ".", null);
        }
        categoryRepository.deleteById(id);
        return new CategoryOperationResult(true, "DELETED",
                "Category " + tranCatCd + " deleted.", existing.get());
    }

    private Map<String, Object> baseHeaderFields(String tranId, String progName) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", tranId);
        fields.put("progName", progName);
        fields.put("curDate", clock.formattedDateMmDdYy());
        fields.put("curTime", clock.formattedTimeHhMmSs());
        return fields;
    }

    private static String validateCodeAndDesc(String tranType, String description) {
        if (tranType == null || tranType.isBlank() || !ALPHANUMERIC_2.matcher(tranType.trim()).matches()) {
            return "Transaction Type code must be 1-2 alphanumeric characters.";
        }
        if (description == null || description.isBlank() || description.trim().length() > 50) {
            return "Transaction Type description must be 1-50 characters.";
        }
        return null;
    }

    private static boolean matchesType(String candidate, String filter) {
        if (filter.isEmpty()) {
            return true;
        }
        return candidate != null && candidate.trim().equalsIgnoreCase(filter);
    }

    private static boolean matchesDescription(String candidate, String filter) {
        if (filter.isEmpty()) {
            return true;
        }
        String text = candidate == null ? "" : candidate.trim().toLowerCase(Locale.ROOT);
        String needle = filter.toLowerCase(Locale.ROOT);
        if (!needle.contains("*")) {
            return text.contains(needle);
        }
        StringBuilder regex = new StringBuilder("^");
        for (char c : needle.toCharArray()) {
            if (c == '*') {
                regex.append(".*");
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        regex.append("$");
        return Pattern.compile(regex.toString()).matcher(text).matches();
    }

    public record TransactionTypeDetail(
            String tranType,
            String tranTypeDesc,
            List<TransactionCategoryEntity> categories) {
    }

    public record OperationResult(
            boolean success,
            String code,
            String message,
            TransactionTypeEntity entity) {
    }

    public record CategoryOperationResult(
            boolean success,
            String code,
            String message,
            TransactionCategoryEntity entity) {
    }
}
