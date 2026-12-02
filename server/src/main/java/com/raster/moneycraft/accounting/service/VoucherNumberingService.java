package com.raster.moneycraft.accounting.service;

import com.raster.moneycraft.accounting.dto.VoucherDtos;
import com.raster.moneycraft.foundation.error.MoneyCraftException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional gap-free voucher number allocator and GSTR-1 Table 13 cancelled/unused tracker.
 * Acquires mc_number_series FOR UPDATE strictly at its MCJ1-TXN-01 lock slot.
 */
@Component
public class VoucherNumberingService {

    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final JdbcTemplate businessJdbcTemplate;

    public VoucherNumberingService(
        @Qualifier("businessJdbcTemplate") JdbcTemplate businessJdbcTemplate
    ) {
        this.businessJdbcTemplate = businessJdbcTemplate;
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public AllocatedVoucherNumber allocateNumber(
        UUID companyId,
        UUID journalId,
        UUID voucherTypeId,
        String numberingMethod,
        boolean preventDuplicateNumbers,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String requestedManualNumber
    ) {
        return allocateNumber(
            companyId,
            journalId,
            voucherTypeId,
            numberingMethod,
            preventDuplicateNumbers,
            fiscalYearId,
            gstRegistrationId,
            requestedManualNumber,
            false
        );
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public AllocatedVoucherNumber allocateNumber(
        UUID companyId,
        UUID journalId,
        UUID voucherTypeId,
        String numberingMethod,
        boolean preventDuplicateNumbers,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String requestedManualNumber,
        boolean preserveExplicitNumber
    ) {
        return allocateNumber(
            companyId,
            journalId,
            voucherTypeId,
            numberingMethod,
            preventDuplicateNumbers,
            fiscalYearId,
            gstRegistrationId,
            requestedManualNumber,
            preserveExplicitNumber,
            null
        );
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public AllocatedVoucherNumber allocateNumber(
        UUID companyId,
        UUID journalId,
        UUID voucherTypeId,
        String numberingMethod,
        boolean preventDuplicateNumbers,
        UUID fiscalYearId,
        UUID gstRegistrationId,
        String requestedManualNumber,
        boolean preserveExplicitNumber,
        LocalDate voucherDate
    ) {
        String trimmedManual = requestedManualNumber == null ? null : requestedManualNumber.trim();
        if (trimmedManual != null && trimmedManual.isEmpty()) {
            trimmedManual = null;
        }
        if (trimmedManual != null && trimmedManual.length() > 32) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-ACC-VOUCHER-NUMBER-TOO-LONG",
                "Voucher Number Too Long",
                "Voucher number must not exceed 32 characters."
            );
        }

        if ("NONE".equals(numberingMethod)) {
            return new AllocatedVoucherNumber(null, trimmedManual, null);
        }

        if ("MANUAL".equals(numberingMethod)) {
            if (trimmedManual == null) {
                throw new MoneyCraftException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "MC-ACC-VOUCHER-NUMBER-REQUIRED",
                    "Manual Voucher Number Required",
                    "Voucher type uses MANUAL numbering; provide a non-blank 'voucherNumber'."
                );
            }
            if (preventDuplicateNumbers) {
                assertUniqueVoucherNumber(companyId, voucherTypeId, fiscalYearId, trimmedManual, journalId);
            }
            return new AllocatedVoucherNumber(null, trimmedManual, null);
        }

        LockedSeriesRow series = ensureAndLockDefaultSeries(
            companyId,
            voucherTypeId,
            fiscalYearId,
            gstRegistrationId
        );

        RestartWindow restartWindow = computeRestartWindow(series.restartPeriodicity(), voucherDate);

        if ("AUTOMATIC_MANUAL_OVERRIDE".equals(numberingMethod) && trimmedManual != null) {
            if (preventDuplicateNumbers) {
                if (restartWindow != null) {
                    assertUniqueVoucherNumberInWindow(
                        companyId, voucherTypeId, restartWindow, trimmedManual, journalId
                    );
                } else {
                    assertUniqueVoucherNumber(companyId, voucherTypeId, fiscalYearId, trimmedManual, journalId);
                }
            }
            Long parsedSeq = tryParsePositiveLong(trimmedManual);
            if (restartWindow == null && parsedSeq != null && parsedSeq >= series.nextNumber()) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_number_series
                       SET next_number = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    parsedSeq + 1L,
                    companyId,
                    series.id()
                );
            }
            return new AllocatedVoucherNumber(series.id(), trimmedManual, parsedSeq);
        }

        if (preserveExplicitNumber && trimmedManual != null) {
            Long parsedSeq = tryParsePositiveLong(trimmedManual);
            if (restartWindow == null && parsedSeq != null && parsedSeq >= series.nextNumber()) {
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_number_series
                       SET next_number = ?,
                           version_no = version_no + 1,
                           updated_at = clock_timestamp()
                     WHERE company_id = ? AND id = ?
                    """,
                    parsedSeq + 1L,
                    companyId,
                    series.id()
                );
            }
            return new AllocatedVoucherNumber(series.id(), trimmedManual, parsedSeq);
        }

        if (restartWindow != null) {
            long seqNo = computeNextWindowSequence(
                companyId,
                voucherTypeId,
                series,
                gstRegistrationId,
                restartWindow
            );
            String formatted = formatSeriesNumber(
                series.prefix(),
                seqNo,
                series.minWidth(),
                series.prefillWithZero(),
                series.suffix()
            );
            while (preventDuplicateNumbers
                && isVoucherNumberInUseInWindow(companyId, voucherTypeId, restartWindow, formatted, journalId)) {
                seqNo++;
                formatted = formatSeriesNumber(
                    series.prefix(),
                    seqNo,
                    series.minWidth(),
                    series.prefillWithZero(),
                    series.suffix()
                );
            }
            businessJdbcTemplate.update(
                """
                UPDATE mc_number_series
                   SET next_number = GREATEST(next_number, ?),
                       version_no = version_no + 1,
                       updated_at = clock_timestamp()
                 WHERE company_id = ? AND id = ?
                """,
                seqNo + 1L,
                companyId,
                series.id()
            );
            return new AllocatedVoucherNumber(series.id(), formatted, seqNo);
        }

        if ("AUTOMATIC_RETAIN_NUMBERS".equals(numberingMethod)) {
            List<AvailableUnusedRow> unusedRows = businessJdbcTemplate.query(
                """
                SELECT id, voucher_number, numeric_seq
                  FROM mc_unused_voucher_number
                 WHERE company_id = ?
                   AND number_series_id = ?
                   AND status = 'AVAILABLE'
                 ORDER BY numeric_seq ASC NULLS LAST, released_at ASC, id ASC
                 LIMIT 1
                   FOR UPDATE
                """,
                (rs, rowNum) -> new AvailableUnusedRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("numeric_seq", Long.class)
                ),
                companyId,
                series.id()
            );
            if (!unusedRows.isEmpty()) {
                AvailableUnusedRow reused = unusedRows.getFirst();
                businessJdbcTemplate.update(
                    """
                    UPDATE mc_unused_voucher_number
                       SET status = 'REUSED',
                           reused_by_journal_id = ?
                     WHERE company_id = ? AND id = ?
                    """,
                    journalId,
                    companyId,
                    reused.id()
                );
                return new AllocatedVoucherNumber(series.id(), reused.voucherNumber(), reused.numericSeq());
            }
        }

        long seqNo = series.nextNumber();
        String formatted = formatSeriesNumber(
            series.prefix(),
            seqNo,
            series.minWidth(),
            series.prefillWithZero(),
            series.suffix()
        );

        while (preventDuplicateNumbers
            && isVoucherNumberInUse(companyId, voucherTypeId, fiscalYearId, formatted, journalId)) {
            seqNo++;
            formatted = formatSeriesNumber(
                series.prefix(),
                seqNo,
                series.minWidth(),
                series.prefillWithZero(),
                series.suffix()
            );
        }

        businessJdbcTemplate.update(
            """
            UPDATE mc_number_series
               SET next_number = ?,
                   version_no = version_no + 1,
                   updated_at = clock_timestamp()
             WHERE company_id = ? AND id = ?
            """,
            seqNo + 1L,
            companyId,
            series.id()
        );

        return new AllocatedVoucherNumber(series.id(), formatted, seqNo);
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void releaseDeletedNumberForReuse(
        UUID companyId,
        UUID numberSeriesId,
        UUID voucherTypeId,
        UUID journalId,
        String voucherNumber,
        Long voucherSeqNo,
        String reason
    ) {
        if (numberSeriesId == null || voucherNumber == null || voucherNumber.isBlank()) {
            return;
        }
        businessJdbcTemplate.query(
            "SELECT id FROM mc_number_series WHERE company_id = ? AND id = ? FOR UPDATE",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            numberSeriesId
        );
        Integer alreadyAvailable = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_unused_voucher_number
             WHERE company_id = ?
               AND number_series_id = ?
               AND voucher_number = ?
               AND status = 'AVAILABLE'
            """,
            Integer.class,
            companyId,
            numberSeriesId,
            voucherNumber.trim()
        );
        if (alreadyAvailable != null && alreadyAvailable > 0) {
            return;
        }
        String cleanReason = reason == null || reason.isBlank()
            ? "Deleted voucher via Alt+D"
            : (reason.trim().length() <= 120 ? reason.trim() : reason.trim().substring(0, 120));
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_unused_voucher_number (
                id, company_id, number_series_id, voucher_type_id,
                voucher_number, numeric_seq, released_from_journal_id,
                released_reason, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'AVAILABLE')
            """,
            UUID.randomUUID(),
            companyId,
            numberSeriesId,
            voucherTypeId,
            voucherNumber.trim(),
            voucherSeqNo,
            journalId,
            cleanReason
        );
    }

    @Transactional(transactionManager = "transactionManager", propagation = Propagation.MANDATORY)
    public void recordCancelledForGstr1(
        UUID companyId,
        UUID numberSeriesId,
        UUID voucherTypeId,
        UUID journalId,
        String voucherNumber,
        Long voucherSeqNo,
        String reason
    ) {
        if (numberSeriesId == null || voucherNumber == null || voucherNumber.isBlank()) {
            return;
        }
        businessJdbcTemplate.query(
            "SELECT id FROM mc_number_series WHERE company_id = ? AND id = ? FOR UPDATE",
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            numberSeriesId
        );
        String cleanReason = reason == null || reason.isBlank()
            ? "Cancelled via Alt+X"
            : (reason.trim().length() <= 120 ? reason.trim() : reason.trim().substring(0, 120));
        businessJdbcTemplate.update(
            """
            INSERT INTO mc_unused_voucher_number (
                id, company_id, number_series_id, voucher_type_id,
                voucher_number, numeric_seq, released_from_journal_id,
                released_reason, status
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'CANCELLED_FOR_GSTR1')
            """,
            UUID.randomUUID(),
            companyId,
            numberSeriesId,
            voucherTypeId,
            voucherNumber,
            voucherSeqNo,
            journalId,
            cleanReason
        );
    }

    public VoucherDtos.NextVoucherNumberResponse previewNextNumber(
        UUID companyId,
        UUID voucherTypeId,
        String voucherTypeName,
        String numberingMethod,
        LocalDate voucherDate
    ) {
        return previewNextNumber(
            companyId,
            voucherTypeId,
            voucherTypeName,
            numberingMethod,
            voucherDate,
            null
        );
    }

    public VoucherDtos.NextVoucherNumberResponse previewNextNumber(
        UUID companyId,
        UUID voucherTypeId,
        String voucherTypeName,
        String numberingMethod,
        LocalDate voucherDate,
        UUID gstRegistrationId
    ) {
        if ("NONE".equals(numberingMethod)) {
            return new VoucherDtos.NextVoucherNumberResponse(
                voucherTypeId,
                voucherTypeName,
                numberingMethod,
                null,
                null,
                null,
                false,
                false
            );
        }
        if ("MANUAL".equals(numberingMethod)) {
            return new VoucherDtos.NextVoucherNumberResponse(
                voucherTypeId,
                voucherTypeName,
                numberingMethod,
                null,
                null,
                null,
                true,
                false
            );
        }

        LocalDate targetDate = voucherDate == null ? LocalDate.now() : voucherDate;
        UUID fiscalYearId = findFiscalYearIdForDate(companyId, targetDate);

        List<LockedSeriesRow> existingSeries = gstRegistrationId != null
            ? businessJdbcTemplate.query(
                """
                SELECT id, prefix, suffix, starting_number, next_number,
                       min_width, prefill_with_zero, restart_periodicity
                  FROM mc_number_series
                 WHERE company_id = ?
                   AND voucher_type_id = ?
                   AND (fiscal_year_id = ? OR fiscal_year_id IS NULL)
                   AND (gst_registration_id = ? OR gst_registration_id IS NULL)
                   AND lower(series_name) = 'default'
                 ORDER BY (gst_registration_id IS NOT NULL) DESC,
                          (fiscal_year_id IS NOT NULL) DESC
                 LIMIT 1
                """,
                (rs, rowNum) -> new LockedSeriesRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("prefix"),
                    rs.getString("suffix"),
                    rs.getLong("starting_number"),
                    rs.getLong("next_number"),
                    rs.getShort("min_width"),
                    rs.getBoolean("prefill_with_zero"),
                    rs.getString("restart_periodicity")
                ),
                companyId,
                voucherTypeId,
                fiscalYearId,
                gstRegistrationId
            )
            : businessJdbcTemplate.query(
                """
                SELECT id, prefix, suffix, starting_number, next_number,
                       min_width, prefill_with_zero, restart_periodicity
                  FROM mc_number_series
                 WHERE company_id = ?
                   AND voucher_type_id = ?
                   AND (fiscal_year_id = ? OR fiscal_year_id IS NULL)
                   AND gst_registration_id IS NULL
                   AND lower(series_name) = 'default'
                 ORDER BY (fiscal_year_id IS NOT NULL) DESC
                 LIMIT 1
                """,
                (rs, rowNum) -> new LockedSeriesRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("prefix"),
                    rs.getString("suffix"),
                    rs.getLong("starting_number"),
                    rs.getLong("next_number"),
                    rs.getShort("min_width"),
                    rs.getBoolean("prefill_with_zero"),
                    rs.getString("restart_periodicity")
                ),
                companyId,
                voucherTypeId,
                fiscalYearId
            );

        if (existingSeries.isEmpty()) {
            return new VoucherDtos.NextVoucherNumberResponse(
                voucherTypeId,
                voucherTypeName,
                numberingMethod,
                "1",
                "1",
                1L,
                false,
                true
            );
        }

        LockedSeriesRow series = existingSeries.getFirst();
        RestartWindow restartWindow = computeRestartWindow(series.restartPeriodicity(), targetDate);
        if (restartWindow != null) {
            long seqNo = computeNextWindowSequence(
                companyId,
                voucherTypeId,
                series,
                gstRegistrationId,
                restartWindow
            );
            String formatted = formatSeriesNumber(
                series.prefix(),
                seqNo,
                series.minWidth(),
                series.prefillWithZero(),
                series.suffix()
            );
            return new VoucherDtos.NextVoucherNumberResponse(
                voucherTypeId,
                voucherTypeName,
                numberingMethod,
                formatted,
                formatted,
                seqNo,
                false,
                true
            );
        }

        if ("AUTOMATIC_RETAIN_NUMBERS".equals(numberingMethod)) {
            List<AvailableUnusedRow> unused = businessJdbcTemplate.query(
                """
                SELECT id, voucher_number, numeric_seq
                  FROM mc_unused_voucher_number
                 WHERE company_id = ?
                   AND number_series_id = ?
                   AND status = 'AVAILABLE'
                 ORDER BY numeric_seq ASC NULLS LAST, released_at ASC, id ASC
                 LIMIT 1
                """,
                (rs, rowNum) -> new AvailableUnusedRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("voucher_number"),
                    rs.getObject("numeric_seq", Long.class)
                ),
                companyId,
                series.id()
            );
            if (!unused.isEmpty()) {
                AvailableUnusedRow first = unused.getFirst();
                return new VoucherDtos.NextVoucherNumberResponse(
                    voucherTypeId,
                    voucherTypeName,
                    numberingMethod,
                    first.voucherNumber(),
                    first.voucherNumber(),
                    first.numericSeq(),
                    false,
                    true
                );
            }
        }

        long seqNo = series.nextNumber();
        String formatted = formatSeriesNumber(
            series.prefix(),
            seqNo,
            series.minWidth(),
            series.prefillWithZero(),
            series.suffix()
        );
        return new VoucherDtos.NextVoucherNumberResponse(
            voucherTypeId,
            voucherTypeName,
            numberingMethod,
            formatted,
            formatted,
            seqNo,
            false,
            true
        );
    }

    public void assertUniqueManualNumberOnAlter(
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        String voucherNumber,
        UUID excludeJournalId
    ) {
        assertUniqueVoucherNumber(companyId, voucherTypeId, fiscalYearId, voucherNumber, excludeJournalId);
    }

    public List<VoucherDtos.UnusedVoucherNumberDto> listAvailableUnusedNumbers(
        UUID companyId,
        UUID voucherTypeId,
        String voucherTypeName
    ) {
        String trimmedName = voucherTypeName == null ? null : voucherTypeName.trim();
        if (trimmedName != null && trimmedName.isEmpty()) {
            trimmedName = null;
        }
        return businessJdbcTemplate.query(
            """
            SELECT u.id, u.voucher_type_id, u.voucher_number, u.numeric_seq, u.status, u.released_reason
              FROM mc_unused_voucher_number u
              JOIN mc_voucher_type vt
                ON vt.company_id = u.company_id AND vt.id = u.voucher_type_id
             WHERE u.company_id = ?
               AND u.status IN ('AVAILABLE', 'CANCELLED_FOR_GSTR1')
               AND (?::uuid IS NULL OR u.voucher_type_id = ?::uuid)
               AND (?::text IS NULL OR lower(vt.name) = lower(?::text))
             ORDER BY u.numeric_seq ASC NULLS LAST, u.released_at ASC, u.id ASC
            """,
            (rs, rowNum) -> new VoucherDtos.UnusedVoucherNumberDto(
                rs.getObject("id", UUID.class),
                rs.getObject("voucher_type_id", UUID.class),
                rs.getString("voucher_number"),
                rs.getObject("numeric_seq", Long.class),
                rs.getString("status"),
                rs.getString("released_reason")
            ),
            companyId,
            voucherTypeId,
            voucherTypeId,
            trimmedName,
            trimmedName
        );
    }

    private LockedSeriesRow ensureAndLockDefaultSeries(
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        UUID gstRegistrationId
    ) {
        // Inherit configured template defaults (e.g., voucher-type-level series with null FY/GSTIN)
        // when lazily materializing a fiscal-year / GSTIN scoped series row.
        List<SeriesTemplateRow> templates = businessJdbcTemplate.query(
            """
            SELECT prefix, suffix, starting_number, min_width, prefill_with_zero, restart_periodicity
              FROM mc_number_series
             WHERE company_id = ?
               AND voucher_type_id = ?
               AND lower(series_name) = 'default'
               AND (fiscal_year_id = ? OR fiscal_year_id IS NULL)
               AND (gst_registration_id = ? OR gst_registration_id IS NULL)
             ORDER BY (fiscal_year_id IS NOT NULL) DESC, (gst_registration_id IS NOT NULL) DESC
             LIMIT 1
            """,
            (rs, rowNum) -> new SeriesTemplateRow(
                rs.getString("prefix"),
                rs.getString("suffix"),
                rs.getLong("starting_number"),
                rs.getShort("min_width"),
                rs.getBoolean("prefill_with_zero"),
                rs.getString("restart_periodicity")
            ),
            companyId,
            voucherTypeId,
            fiscalYearId,
            gstRegistrationId
        );
        SeriesTemplateRow tpl = templates.isEmpty()
            ? new SeriesTemplateRow("", "", 1L, 1, false, "YEARLY")
            : templates.getFirst();

        businessJdbcTemplate.update(
            """
            INSERT INTO mc_number_series (
                id, company_id, voucher_type_id, fiscal_year_id, gst_registration_id,
                series_name, prefix, suffix, starting_number, next_number, min_width,
                prefill_with_zero, restart_periodicity
            ) VALUES (?, ?, ?, ?, ?, 'Default', ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (
                company_id,
                voucher_type_id,
                COALESCE(fiscal_year_id, '00000000-0000-0000-0000-000000000000'::uuid),
                COALESCE(gst_registration_id, '00000000-0000-0000-0000-000000000000'::uuid),
                lower(series_name)
            ) DO NOTHING
            """,
            UUID.randomUUID(),
            companyId,
            voucherTypeId,
            fiscalYearId,
            gstRegistrationId,
            tpl.prefix(),
            tpl.suffix(),
            tpl.startingNumber(),
            tpl.startingNumber(),
            (short) tpl.minWidth(),
            tpl.prefillWithZero(),
            tpl.restartPeriodicity()
        );

        List<LockedSeriesRow> locked = businessJdbcTemplate.query(
            """
            SELECT id, prefix, suffix, starting_number, next_number,
                   min_width, prefill_with_zero, restart_periodicity
              FROM mc_number_series
             WHERE company_id = ?
               AND voucher_type_id = ?
               AND COALESCE(fiscal_year_id, ?::uuid) = COALESCE(?::uuid, ?::uuid)
               AND COALESCE(gst_registration_id, ?::uuid) = COALESCE(?::uuid, ?::uuid)
               AND lower(series_name) = 'default'
               FOR UPDATE
            """,
            (rs, rowNum) -> new LockedSeriesRow(
                rs.getObject("id", UUID.class),
                rs.getString("prefix"),
                rs.getString("suffix"),
                rs.getLong("starting_number"),
                rs.getLong("next_number"),
                rs.getShort("min_width"),
                rs.getBoolean("prefill_with_zero"),
                rs.getString("restart_periodicity")
            ),
            companyId,
            voucherTypeId,
            ZERO_UUID,
            fiscalYearId,
            ZERO_UUID,
            ZERO_UUID,
            gstRegistrationId,
            ZERO_UUID
        );
        if (locked.isEmpty()) {
            throw new IllegalStateException("Failed to lock mc_number_series for voucherType=" + voucherTypeId);
        }
        return locked.getFirst();
    }

    private UUID findFiscalYearIdForDate(UUID companyId, LocalDate date) {
        List<UUID> rows = businessJdbcTemplate.query(
            """
            SELECT id
              FROM mc_fiscal_year
             WHERE company_id = ?
               AND start_date <= ?
               AND end_date >= ?
             LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            companyId,
            date,
            date
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void assertUniqueVoucherNumber(
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        String voucherNumber,
        UUID excludeJournalId
    ) {
        if (isVoucherNumberInUse(companyId, voucherTypeId, fiscalYearId, voucherNumber, excludeJournalId)) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-ACC-VOUCHER-NUMBER-DUPLICATE",
                "Duplicate Voucher Number",
                "Voucher number '" + voucherNumber + "' already exists for this voucher type and fiscal year."
            );
        }
    }

    private boolean isVoucherNumberInUse(
        UUID companyId,
        UUID voucherTypeId,
        UUID fiscalYearId,
        String voucherNumber,
        UUID excludeJournalId
    ) {
        Integer cnt = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_journal
             WHERE company_id = ?
               AND voucher_type_id = ?
               AND COALESCE(fiscal_year_id, ?::uuid) = COALESCE(?::uuid, ?::uuid)
               AND voucher_number = ?
               AND (?::uuid IS NULL OR id <> ?::uuid)
            """,
            Integer.class,
            companyId,
            voucherTypeId,
            ZERO_UUID,
            fiscalYearId,
            ZERO_UUID,
            voucherNumber,
            excludeJournalId,
            excludeJournalId
        );
        return cnt != null && cnt > 0;
    }

    private void assertUniqueVoucherNumberInWindow(
        UUID companyId,
        UUID voucherTypeId,
        RestartWindow window,
        String voucherNumber,
        UUID excludeJournalId
    ) {
        if (isVoucherNumberInUseInWindow(companyId, voucherTypeId, window, voucherNumber, excludeJournalId)) {
            throw new MoneyCraftException(
                HttpStatus.CONFLICT,
                "MC-ACC-VOUCHER-NUMBER-DUPLICATE",
                "Duplicate Voucher Number",
                "Voucher number '" + voucherNumber + "' already exists for this voucher type in period "
                    + window.startDate() + ".." + window.endDate() + "."
            );
        }
    }

    private boolean isVoucherNumberInUseInWindow(
        UUID companyId,
        UUID voucherTypeId,
        RestartWindow window,
        String voucherNumber,
        UUID excludeJournalId
    ) {
        Integer cnt = businessJdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
              FROM mc_journal
             WHERE company_id = ?
               AND voucher_type_id = ?
               AND voucher_date >= ?
               AND voucher_date <= ?
               AND voucher_number = ?
               AND (?::uuid IS NULL OR id <> ?::uuid)
            """,
            Integer.class,
            companyId,
            voucherTypeId,
            window.startDate(),
            window.endDate(),
            voucherNumber,
            excludeJournalId,
            excludeJournalId
        );
        return cnt != null && cnt > 0;
    }

    private long computeNextWindowSequence(
        UUID companyId,
        UUID voucherTypeId,
        LockedSeriesRow series,
        UUID gstRegistrationId,
        RestartWindow window
    ) {
        Long maxSeq = businessJdbcTemplate.queryForObject(
            """
            SELECT MAX(voucher_seq_no)
              FROM mc_journal
             WHERE company_id = ?
               AND voucher_type_id = ?
               AND (number_series_id = ? OR number_series_id IS NULL)
               AND (?::uuid IS NULL OR company_gstin_id = ?::uuid)
               AND voucher_date >= ?
               AND voucher_date <= ?
               AND voucher_seq_no IS NOT NULL
            """,
            Long.class,
            companyId,
            voucherTypeId,
            series.id(),
            gstRegistrationId,
            gstRegistrationId,
            window.startDate(),
            window.endDate()
        );
        if (maxSeq == null) {
            return series.startingNumber();
        }
        return Math.max(series.startingNumber(), maxSeq + 1L);
    }

    static RestartWindow computeRestartWindow(String restartPeriodicity, LocalDate voucherDate) {
        if (restartPeriodicity == null || voucherDate == null) {
            return null;
        }
        String norm = restartPeriodicity.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "DAILY" -> new RestartWindow(voucherDate, voucherDate);
            case "WEEKLY" -> {
                LocalDate weekStart = voucherDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new RestartWindow(weekStart, weekStart.plusDays(6));
            }
            case "MONTHLY" -> new RestartWindow(
                voucherDate.withDayOfMonth(1),
                voucherDate.withDayOfMonth(voucherDate.lengthOfMonth())
            );
            default -> null;
        };
    }

    static record RestartWindow(LocalDate startDate, LocalDate endDate) {
    }

    private static Long tryParsePositiveLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long val = Long.parseLong(raw.trim());
            return val > 0 ? val : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static String formatSeriesNumber(
        String prefix,
        long seqNo,
        int minWidth,
        boolean prefillWithZero,
        String suffix
    ) {
        String digits = Long.toString(seqNo);
        if (prefillWithZero && minWidth > digits.length()) {
            digits = "0".repeat(minWidth - digits.length()) + digits;
        }
        String pfx = prefix == null ? "" : prefix;
        String sfx = suffix == null ? "" : suffix;
        return pfx + digits + sfx;
    }

    public record AllocatedVoucherNumber(
        UUID numberSeriesId,
        String voucherNumber,
        Long voucherSeqNo
    ) {
    }

    private record LockedSeriesRow(
        UUID id,
        String prefix,
        String suffix,
        long startingNumber,
        long nextNumber,
        int minWidth,
        boolean prefillWithZero,
        String restartPeriodicity
    ) {
    }

    private record AvailableUnusedRow(
        UUID id,
        String voucherNumber,
        Long numericSeq
    ) {
    }

    private record SeriesTemplateRow(
        String prefix,
        String suffix,
        long startingNumber,
        int minWidth,
        boolean prefillWithZero,
        String restartPeriodicity
    ) {
    }
}
