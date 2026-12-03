package com.raster.moneycraft.desktop.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Hierarchical Trial Balance group or ledger row DTO ({@code GAP-W5-SWG-003}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TrialBalanceRowDto(
    UUID id,
    UUID groupId,
    String groupName,
    UUID ledgerId,
    String ledgerName,
    UUID parentGroupId,
    String code,
    String name,
    String nature,
    String rowType,
    int depthLevel,
    BigDecimal openingDebit,
    BigDecimal openingCredit,
    BigDecimal periodDebit,
    BigDecimal periodCredit,
    BigDecimal closingDebit,
    BigDecimal closingCredit,
    List<TrialBalanceRowDto> children
) {
    public TrialBalanceRowDto {
        children = children == null ? List.of() : List.copyOf(children);
    }

    public TrialBalanceRowDto(
        UUID id,
        String name,
        String nature,
        BigDecimal openingDebit,
        BigDecimal openingCredit,
        BigDecimal periodDebit,
        BigDecimal periodCredit,
        BigDecimal closingDebit,
        BigDecimal closingCredit
    ) {
        this(
            id, null, null, null, null, null, null, name, nature, "GROUP", 0,
            openingDebit, openingCredit, periodDebit, periodCredit, closingDebit, closingCredit, List.of()
        );
    }

    public UUID effectiveGroupId() {
        if (groupId != null) {
            return groupId;
        }
        return !"LEDGER".equalsIgnoreCase(rowType) ? id : null;
    }

    public UUID effectiveLedgerId() {
        if (ledgerId != null) {
            return ledgerId;
        }
        return "LEDGER".equalsIgnoreCase(rowType) ? id : null;
    }

    public String displayName() {
        if (name != null && !name.isBlank()) {
            return name;
        }
        if (ledgerName != null && !ledgerName.isBlank()) {
            return ledgerName;
        }
        return groupName != null ? groupName : "";
    }
}
