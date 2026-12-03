import { ExactDecimal } from '../../core/money/exact-decimal';
import {
  BalanceSheetFormat,
  FinancialStatementLineDto,
  ReportRoundingScale,
  TrialBalanceRowDto,
} from './reports.models';

/**
 * Shared Wave 5 Financial Report Analytical Utilities (`GAP-W5-WEB-001` & `GAP-W5-WEB-003`).
 *
 * Strictly pure `ExactDecimal` (`bigint`) arithmetic — zero IEEE-754 floating-point math.
 */

export type AutoColumnInterval =
  | 'MONTHLY'
  | 'QUARTERLY'
  | 'HALF_YEARLY'
  | 'YEARLY'
  | 'PREVIOUS_FY';

export interface ComparativeColumnSpec {
  readonly id: string;
  readonly label: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly asOfDate: string;
  readonly includeOptional: boolean;
  readonly includePostDated: boolean;
}

export interface ReportBasisSettings {
  readonly includeOptional: boolean;
  readonly includePostDated: boolean;
  readonly roundingScale: ReportRoundingScale;
  readonly format?: BalanceSheetFormat;
  readonly showOpening?: boolean;
  readonly showTransactions?: boolean;
  readonly showPercentages?: boolean;
}

export interface SwitchTargetOption {
  readonly id: string;
  readonly label: string;
  readonly subtitle?: string;
  readonly kind?: string;
}

export function exactParseOrZero(wire: string | null | undefined, scale = 2): ExactDecimal {
  if (!wire) {
    return ExactDecimal.zero(scale);
  }
  return ExactDecimal.tryParse(wire, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
}

export function exactSumStrings(values: readonly (string | null | undefined)[], scale = 2): string {
  let acc = ExactDecimal.zero(scale);
  for (const val of values) {
    acc = acc.add(exactParseOrZero(val, scale), scale);
  }
  return acc.toWireString(scale);
}

export function exactSubtractStrings(a: string, b: string, scale = 2): string {
  return exactParseOrZero(a, scale).sub(exactParseOrZero(b, scale), scale).toWireString(scale);
}

export function exactPercentOfBase(amountWire: string, baseWire: string): string {
  const num = exactParseOrZero(amountWire, 6).abs();
  const den = exactParseOrZero(baseWire, 6).abs();
  if (num.isZero() || den.isZero()) {
    return '0.00';
  }
  return num.mulScaled(ExactDecimal.fromInt(100, 2), 6, 'HALF_UP').divHalfUp(den, 2).toWireString(2);
}

export function isServerScaled(serverScale?: ReportRoundingScale | null): boolean {
  return Boolean(serverScale && serverScale !== 'UNITS' && serverScale !== 'ACTUAL');
}

/**
 * Formats a wire decimal string for display without double-scaling when the backend
 * has already divided the payload by `serverScale` (`DEFECT-W5-001` fix).
 * Only applies client-side division when the server returned unscaled `UNITS`/`ACTUAL`
 * (e.g. local scale selector or client-only `MILLIONS`).
 */
export function scaleDisplayWire(
  wire: string,
  displayScale: 'DEFAULT' | ReportRoundingScale | 'MILLIONS',
  serverScale: ReportRoundingScale | null | undefined,
  currencyScale = 2,
): string {
  if (isServerScaled(serverScale)) {
    return wire;
  }
  return scaleExactWire(wire, displayScale, currencyScale);
}

export interface ParsedDrillRoute {
  readonly path: string;
  readonly queryParams: Readonly<Record<string, string>>;
}

/**
 * Splits query parameters cleanly from a backend drill-down route string and normalizes
 * any legacy route aliases before passing to `Router` or `NavigationStackStore` (`DEFECT-W5-003`).
 */
export function parseReportDrillRoute(
  rawRoute: string | null | undefined,
  fallbackPath = '/app/coa',
): ParsedDrillRoute {
  const trimmed = (rawRoute ?? '').trim();
  if (!trimmed) {
    return { path: fallbackPath, queryParams: {} };
  }
  const qIdx = trimmed.indexOf('?');
  let path = qIdx >= 0 ? trimmed.slice(0, qIdx) : trimmed;
  const queryParams: Record<string, string> = {};
  if (qIdx >= 0) {
    const search = new URLSearchParams(trimmed.slice(qIdx + 1));
    search.forEach((value, key) => {
      queryParams[key] = value;
    });
  }

  if (path === '/app/inventory/stock-summary') {
    path = '/app/reports/stock-summary';
  } else if (path === '/app/inventory/stock-categories') {
    path = '/app/inventory/stock-groups';
    if (!queryParams['tab']) {
      queryParams['tab'] = 'categories';
    }
  } else if (path === '/app/masters/cost-categories') {
    path = '/app/masters/cost-centres';
    if (!queryParams['tab']) {
      queryParams['tab'] = 'categories';
    }
  } else if (path === '/app/reports/bills-ageing') {
    const typeVal = (queryParams['type'] ?? '').toUpperCase();
    path = typeVal === 'PAYABLES' ? '/app/reports/bills-payable' : '/app/reports/bills-receivable';
    delete queryParams['type'];
  }

  return { path, queryParams };
}

export function scaleExactWire(
  wire: string,
  scaleFactor: 'DEFAULT' | ReportRoundingScale | 'MILLIONS',
  currencyScale = 2,
): string {
  if (scaleFactor === 'DEFAULT' || scaleFactor === 'UNITS' || scaleFactor === 'ACTUAL') {
    return wire;
  }
  const dec = ExactDecimal.tryParse(wire, currencyScale, 'HALF_UP');
  if (!dec) {
    return wire;
  }
  const divisor =
    scaleFactor === 'HUNDREDS'
      ? 100
      : scaleFactor === 'THOUSANDS'
        ? 1000
        : scaleFactor === 'LAKHS'
          ? 100000
          : scaleFactor === 'MILLIONS'
            ? 1000000
            : 10000000;
  return dec.divHalfUp(ExactDecimal.fromInt(divisor, 0), currencyScale).toWireString(currencyScale);
}

/**
 * Recursively locates an Account Group at ANY nesting depth inside a Trial Balance tree
 * (`GAP-W5-WEB-001` fix — replaces depth-0-only `r.groupRows.find(...)`).
 */
export function findTrialBalanceGroupRecursive(
  rows: readonly TrialBalanceRowDto[],
  groupId?: string | null,
  groupName?: string | null,
): TrialBalanceRowDto | null {
  const normalizedName = groupName?.trim().toLowerCase() ?? null;
  for (const row of rows) {
    const idMatch =
      Boolean(groupId) &&
      (row.id === groupId || row.groupId === groupId);
    const nameMatch =
      !groupId &&
      Boolean(normalizedName) &&
      row.name.trim().toLowerCase() === normalizedName;
    if (row.rowType === 'GROUP' && (idMatch || nameMatch)) {
      return row;
    }
    if (row.children && row.children.length > 0) {
      const nested = findTrialBalanceGroupRecursive(row.children, groupId, groupName);
      if (nested) {
        return nested;
      }
    }
  }
  // Secondary pass matching by name when ID was synthetic (e.g., groupName passed from P&L/BS)
  if (normalizedName) {
    for (const row of rows) {
      if (row.rowType === 'GROUP' && row.name.trim().toLowerCase() === normalizedName) {
        return row;
      }
      if (row.children && row.children.length > 0) {
        const nested = findTrialBalanceGroupRecursive(row.children, null, groupName);
        if (nested) {
          return nested;
        }
      }
    }
  }
  return null;
}

/**
 * Recursively flattens a Trial Balance row list expanding ONLY groups that are either globally
 * detailed OR individually exploded via `Shift+Enter` (`explodedRowKeys`).
 */
export function flattenTrialBalanceRows(
  rows: readonly TrialBalanceRowDto[],
  detailedMode: boolean,
  explodedRowKeys: ReadonlySet<string>,
  hiddenKeys: ReadonlySet<string>,
  baseDepth = 0,
): readonly TrialBalanceRowDto[] {
  const out: TrialBalanceRowDto[] = [];
  for (const row of rows) {
    const rowKey = `${row.rowType}:${row.id}`;
    if (hiddenKeys.has(rowKey)) {
      continue;
    }
    const adjustedRow =
      row.rowType === 'GROUP' && row.children.length > 0
        ? recomputeTrialBalanceGroupAfterChildHides(row, hiddenKeys, baseDepth)
        : { ...row, depthLevel: baseDepth };
    out.push(adjustedRow);

    const shouldExpand =
      row.rowType === 'GROUP' &&
      row.children.length > 0 &&
      (detailedMode || explodedRowKeys.has(rowKey));
    if (shouldExpand) {
      out.push(
        ...flattenTrialBalanceRows(
          row.children,
          detailedMode,
          explodedRowKeys,
          hiddenKeys,
          baseDepth + 1,
        ),
      );
    }
  }
  return out;
}

function collectHiddenDescendantSums(
  row: TrialBalanceRowDto,
  hiddenKeys: ReadonlySet<string>,
  scale = 2,
): {
  opDr: ExactDecimal;
  opCr: ExactDecimal;
  perDr: ExactDecimal;
  perCr: ExactDecimal;
  clDr: ExactDecimal;
  clCr: ExactDecimal;
} {
  let opDr = ExactDecimal.zero(scale);
  let opCr = ExactDecimal.zero(scale);
  let perDr = ExactDecimal.zero(scale);
  let perCr = ExactDecimal.zero(scale);
  let clDr = ExactDecimal.zero(scale);
  let clCr = ExactDecimal.zero(scale);

  for (const child of row.children) {
    const childKey = `${child.rowType}:${child.id}`;
    if (hiddenKeys.has(childKey)) {
      opDr = opDr.add(exactParseOrZero(child.openingDebit, scale), scale);
      opCr = opCr.add(exactParseOrZero(child.openingCredit, scale), scale);
      perDr = perDr.add(exactParseOrZero(child.periodDebit, scale), scale);
      perCr = perCr.add(exactParseOrZero(child.periodCredit, scale), scale);
      clDr = clDr.add(exactParseOrZero(child.closingDebit, scale), scale);
      clCr = clCr.add(exactParseOrZero(child.closingCredit, scale), scale);
    } else if (child.children && child.children.length > 0) {
      const sub = collectHiddenDescendantSums(child, hiddenKeys, scale);
      opDr = opDr.add(sub.opDr, scale);
      opCr = opCr.add(sub.opCr, scale);
      perDr = perDr.add(sub.perDr, scale);
      perCr = perCr.add(sub.perCr, scale);
      clDr = clDr.add(sub.clDr, scale);
      clCr = clCr.add(sub.clCr, scale);
    }
  }
  return { opDr, opCr, perDr, perCr, clDr, clCr };
}

function recomputeTrialBalanceGroupAfterChildHides(
  row: TrialBalanceRowDto,
  hiddenKeys: ReadonlySet<string>,
  depthLevel: number,
  scale = 2,
): TrialBalanceRowDto {
  if (hiddenKeys.size === 0) {
    return { ...row, depthLevel };
  }
  const hidden = collectHiddenDescendantSums(row, hiddenKeys, scale);
  if (
    hidden.opDr.isZero() &&
    hidden.opCr.isZero() &&
    hidden.perDr.isZero() &&
    hidden.perCr.isZero() &&
    hidden.clDr.isZero() &&
    hidden.clCr.isZero()
  ) {
    return { ...row, depthLevel };
  }
  return {
    ...row,
    depthLevel,
    openingDebit: exactParseOrZero(row.openingDebit, scale).sub(hidden.opDr, scale).toWireString(scale),
    openingCredit: exactParseOrZero(row.openingCredit, scale).sub(hidden.opCr, scale).toWireString(scale),
    periodDebit: exactParseOrZero(row.periodDebit, scale).sub(hidden.perDr, scale).toWireString(scale),
    periodCredit: exactParseOrZero(row.periodCredit, scale).sub(hidden.perCr, scale).toWireString(scale),
    closingDebit: exactParseOrZero(row.closingDebit, scale).sub(hidden.clDr, scale).toWireString(scale),
    closingCredit: exactParseOrZero(row.closingCredit, scale).sub(hidden.clCr, scale).toWireString(scale),
  };
}

/**
 * Recomputes a FinancialStatementLineDto (BS / P&L) deducting any individually hidden children
 * via ExactDecimal without double-deducting descendants of already-hidden sub-groups.
 */
export function filterStatementLinesExact(
  lines: readonly FinancialStatementLineDto[],
  prefix: string,
  hiddenKeys: ReadonlySet<string>,
  scale = 2,
): readonly FinancialStatementLineDto[] {
  const result: FinancialStatementLineDto[] = [];
  for (const line of lines) {
    const key = `${prefix}:${line.id}`;
    if (hiddenKeys.has(key)) {
      continue;
    }
    if (!line.children || line.children.length === 0) {
      result.push(line);
      continue;
    }
    let hiddenChildTotal = ExactDecimal.zero(scale);
    const visibleChildren: FinancialStatementLineDto[] = [];
    for (const ch of line.children) {
      const chKey = `${key}:${ch.id}`;
      if (hiddenKeys.has(chKey)) {
        hiddenChildTotal = hiddenChildTotal.add(exactParseOrZero(ch.amount, scale), scale);
      } else {
        visibleChildren.push(ch);
      }
    }
    const adjustedAmount = hiddenChildTotal.isZero()
      ? line.amount
      : exactParseOrZero(line.amount, scale).sub(hiddenChildTotal, scale).toWireString(scale);
    result.push({
      ...line,
      amount: adjustedAmount,
      children: visibleChildren,
    });
  }
  return result;
}

/**
 * Matches a statement line across comparative period reports by groupId, ledgerId, id, or normalized name.
 */
export function lookupComparativeStatementAmount(
  lines: readonly FinancialStatementLineDto[],
  target: FinancialStatementLineDto,
): string {
  const normName = target.name.trim().toLowerCase();
  const findInTree = (list: readonly FinancialStatementLineDto[]): FinancialStatementLineDto | null => {
    for (const l of list) {
      if (
        (target.groupId && l.groupId && target.groupId === l.groupId) ||
        (target.ledgerId && l.ledgerId && target.ledgerId === l.ledgerId) ||
        (target.id && l.id && target.id === l.id) ||
        l.name.trim().toLowerCase() === normName
      ) {
        return l;
      }
      if (l.children && l.children.length > 0) {
        const sub = findInTree(l.children);
        if (sub) return sub;
      }
    }
    return null;
  };
  return findInTree(lines)?.amount ?? '0.00';
}

export function lookupComparativeTrialBalanceRow(
  rows: readonly TrialBalanceRowDto[],
  target: TrialBalanceRowDto,
): TrialBalanceRowDto | null {
  const normName = target.name.trim().toLowerCase();
  const search = (list: readonly TrialBalanceRowDto[]): TrialBalanceRowDto | null => {
    for (const r of list) {
      if (
        r.rowType === target.rowType &&
        (r.id === target.id ||
          (target.groupId && r.groupId === target.groupId) ||
          (target.ledgerId && r.ledgerId === target.ledgerId) ||
          r.name.trim().toLowerCase() === normName)
      ) {
        return r;
      }
      if (r.children && r.children.length > 0) {
        const nested = search(r.children);
        if (nested) return nested;
      }
    }
    return null;
  };
  return search(rows);
}

function formatIsoDate(year: number, monthIndex0: number, day: number): string {
  const d = new Date(Date.UTC(year, monthIndex0, day));
  return d.toISOString().slice(0, 10);
}

function lastDayOfMonth(year: number, monthIndex0: number): string {
  const d = new Date(Date.UTC(year, monthIndex0 + 1, 0));
  return d.toISOString().slice(0, 10);
}

const MONTH_SHORT = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
] as const;

/**
 * Generates live sub-period ComparativeColumnSpec entries for TallyPrime `Alt+N` Auto Columns
 * (`MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`, `PREVIOUS_FY`).
 */
export function generateAutoColumnPeriods(
  interval: AutoColumnInterval,
  fyFrom: string,
  fyTo: string,
  includeOptional = false,
  includePostDated = false,
): readonly ComparativeColumnSpec[] {
  const start = new Date(`${fyFrom}T00:00:00Z`);
  const end = new Date(`${fyTo}T00:00:00Z`);
  const startYear = Number.isNaN(start.getTime()) ? 2025 : start.getUTCFullYear();
  const startMonth = Number.isNaN(start.getTime()) ? 3 : start.getUTCMonth(); // April = 3
  const endYear = Number.isNaN(end.getTime()) ? startYear + 1 : end.getUTCFullYear();

  if (interval === 'PREVIOUS_FY' || interval === 'YEARLY') {
    const prevFrom = formatIsoDate(startYear - 1, startMonth, 1);
    const prevTo = formatIsoDate(endYear - 1, Number.isNaN(end.getTime()) ? 2 : end.getUTCMonth(), Number.isNaN(end.getTime()) ? 31 : end.getUTCDate());
    return [
      {
        id: `auto-prev-fy-${prevFrom}`,
        label: `FY ${startYear - 1}-${String(endYear - 1).slice(-2)}`,
        fromDate: prevFrom,
        toDate: prevTo,
        asOfDate: prevTo,
        includeOptional,
        includePostDated,
      },
    ];
  }

  if (interval === 'HALF_YEARLY') {
    const h1Start = formatIsoDate(startYear, startMonth, 1);
    const h1EndDate = new Date(Date.UTC(startYear, startMonth + 6, 0));
    const h1End = h1EndDate.toISOString().slice(0, 10);
    const h2StartDate = new Date(Date.UTC(startYear, startMonth + 6, 1));
    const h2Start = h2StartDate.toISOString().slice(0, 10);
    return [
      {
        id: `auto-h1-${h1Start}`,
        label: 'H1 (Apr–Sep)',
        fromDate: h1Start,
        toDate: h1End,
        asOfDate: h1End,
        includeOptional,
        includePostDated,
      },
      {
        id: `auto-h2-${h2Start}`,
        label: 'H2 (Oct–Mar)',
        fromDate: h2Start,
        toDate: fyTo,
        asOfDate: fyTo,
        includeOptional,
        includePostDated,
      },
    ];
  }

  if (interval === 'QUARTERLY') {
    const quarters: ComparativeColumnSpec[] = [];
    for (let q = 0; q < 4; q += 1) {
      const qStartDate = new Date(Date.UTC(startYear, startMonth + q * 3, 1));
      const qEndDate = new Date(Date.UTC(startYear, startMonth + (q + 1) * 3, 0));
      const qFrom = qStartDate.toISOString().slice(0, 10);
      const qTo = qEndDate.toISOString().slice(0, 10);
      quarters.push({
        id: `auto-q${q + 1}-${qFrom}`,
        label: `Q${q + 1} (${MONTH_SHORT[qStartDate.getUTCMonth()]}–${MONTH_SHORT[qEndDate.getUTCMonth()]})`,
        fromDate: qFrom,
        toDate: qTo,
        asOfDate: qTo,
        includeOptional,
        includePostDated,
      });
    }
    return quarters;
  }

  // MONTHLY (12 months of active FY)
  const months: ComparativeColumnSpec[] = [];
  for (let m = 0; m < 12; m += 1) {
    const cur = new Date(Date.UTC(startYear, startMonth + m, 1));
    const y = cur.getUTCFullYear();
    const mo = cur.getUTCMonth();
    const mFrom = formatIsoDate(y, mo, 1);
    const mTo = lastDayOfMonth(y, mo);
    months.push({
      id: `auto-m-${mFrom}`,
      label: `${MONTH_SHORT[mo]} ${String(y).slice(-2)}`,
      fromDate: mFrom,
      toDate: mTo,
      asOfDate: mTo,
      includeOptional,
      includePostDated,
    });
  }
  return months;
}
