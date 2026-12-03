import { BalanceSide } from '../masters/masters.models';

/**
 * MoneyCraft 1.0.0 — Wave 6 Statutory Compliance (Multi-GSTIN, Rule Packs,
 * GSTR-1/2B/3B/9, Rel 7.2 IMS Reconciliation & GSTIN Lookup, e-Invoice/EWB Registers,
 * TDS 26Q / TCS 27EQ / Protean FVU 1.2) & MCA Edit Log / MC-AUDIT-2 Models.
 *
 * Every monetary value, tax rate, ITC reduction, and quantity is string-encoded
 * for exact `ExactDecimal` (`bigint`) arithmetic (zero IEEE-754 float math).
 */

export type GstRegistrationKind = 'REGULAR' | 'COMPOSITION' | 'ISD' | 'SEZ';
export type Gstr1Periodicity = 'MONTHLY' | 'QUARTERLY';
export type GstSupplyNature = 'INTRA_STATE' | 'INTER_STATE' | 'SEZ' | 'EXPORT' | 'EXEMPT';

// ---------------------------------------------------------------------------
// 1. Multi-GSTIN Registrations & Date-Effective Statutory Rule Packs
// ---------------------------------------------------------------------------

export interface GstRegistrationMaster {
  readonly id: string;
  readonly companyId?: string;
  readonly registrationName?: string | null;
  readonly gstin: string;
  readonly stateCode: string;
  readonly stateName?: string | null;
  readonly registrationType: GstRegistrationKind;
  readonly effectiveFrom: string;
  readonly effectiveTo?: string | null;
  readonly gstr1Periodicity: Gstr1Periodicity;
  readonly lutBondNumber?: string | null;
  readonly lutValidFrom?: string | null;
  readonly lutValidTo?: string | null;
  readonly eInvoiceApplicable: boolean;
  readonly eInvoiceEffectiveFrom?: string | null;
  readonly einvoiceBillFromPlace?: string | null;
  readonly eWayBillApplicable: boolean;
  readonly ewayBillApplicableFrom?: string | null;
  readonly eWayBillThreshold?: string | null;
  readonly defaultGstRatePct?: string | null;
  readonly defaultHsnSacCode?: string | null;
  readonly isPrimary: boolean;
  readonly active?: boolean;
  readonly versionNo: number;
}

export interface UpsertGstRegistrationRequest {
  readonly registrationName?: string | null;
  readonly gstin: string;
  readonly stateCode: string;
  readonly stateName?: string | null;
  readonly registrationType: GstRegistrationKind;
  readonly effectiveFrom: string;
  readonly effectiveTo?: string | null;
  readonly gstr1Periodicity: Gstr1Periodicity;
  readonly lutBondNumber?: string | null;
  readonly lutValidFrom?: string | null;
  readonly lutValidTo?: string | null;
  readonly eInvoiceApplicable: boolean;
  readonly eInvoiceEffectiveFrom?: string | null;
  readonly einvoiceBillFromPlace?: string | null;
  readonly eWayBillApplicable: boolean;
  readonly ewayBillApplicableFrom?: string | null;
  readonly eWayBillThreshold?: string | null;
  readonly defaultGstRatePct?: string | null;
  readonly defaultHsnSacCode?: string | null;
  readonly isPrimary: boolean;
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface StatutoryRulePackDto {
  readonly id: string;
  readonly packCode: string;
  readonly jurisdiction: string;
  readonly effectiveFrom: string;
  readonly effectiveTo?: string | null;
  readonly b2clThreshold?: string | null;
  readonly eWayBillThreshold?: string | null;
  readonly gstSlabs?: readonly string[] | null;
  readonly tdsSections?: readonly TdsNatureDto[];
  readonly signatureStatus?: string;
}

// ---------------------------------------------------------------------------
// 2. GST Compute Preview (`POST /gst/compute-preview`) & Uncertain Transactions
// ---------------------------------------------------------------------------

export interface GstLineBreakupDto {
  readonly lineNo?: number;
  readonly description: string;
  readonly hsnSacCode?: string | null;
  readonly rateSourceLevel?: string;
  readonly gstRatePct: string;
  readonly cessRatePct?: string | null;
  readonly cessPerUnit?: string | null;
  readonly assessableValue: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly igstAmount: string;
  readonly cessAmount: string;
  readonly totalTaxAmount: string;
  readonly isDeemedMrpValuation?: boolean;
}

export interface GstSlabTotalDto {
  readonly gstRatePct: string;
  readonly assessableValue: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly igstAmount: string;
  readonly cessAmount: string;
  readonly totalTaxAmount: string;
}

export interface GstSuggestedTaxLineDto {
  readonly dutyHead: 'CGST' | 'SGST_UTGST' | 'IGST' | 'CESS';
  readonly ledgerId?: string | null;
  readonly ledgerName: string;
  readonly side?: BalanceSide;
  readonly ratePct: string;
  readonly amount: string;
}

export interface GstComputePreviewResponse {
  readonly supplyNature: GstSupplyNature;
  readonly companyStateCode: string;
  readonly placeOfSupplyState: string;
  readonly lineBreakups: readonly GstLineBreakupDto[];
  readonly slabTotals: readonly GstSlabTotalDto[];
  readonly totalAssessableValue: string;
  readonly totalCgst: string;
  readonly totalSgst: string;
  readonly totalIgst: string;
  readonly totalCess: string;
  readonly totalTax: string;
  readonly suggestedTaxLines: readonly GstSuggestedTaxLineDto[];
}

export interface UncertainTransactionDto {
  readonly voucherId: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly voucherNumber: string;
  readonly partyName: string;
  readonly partyGstin?: string | null;
  readonly exceptionCode: string;
  readonly uncertainReasonCode?: string | null;
  readonly exceptionReason: string;
  readonly taxableAmount: string;
  readonly computedTaxAmount: string;
  readonly bookedTaxAmount: string;
  readonly differenceAmount: string;
  readonly conflictAccepted?: boolean;
  readonly acceptedReason?: string | null;
}

export interface AcceptGstConflictRequest {
  readonly reason: string;
}

export interface ResolveUncertainTransactionRequest {
  readonly partyGstin?: string | null;
  readonly placeOfSupplyState?: string | null;
  readonly hsnSacCode?: string | null;
  readonly gstRatePct?: string | null;
  readonly cessRatePct?: string | null;
  readonly cessPerUnit?: string | null;
  readonly exportType?: string | null;
  readonly shippingBillNo?: string | null;
  readonly shippingBillDate?: string | null;
  readonly shippingPortCode?: string | null;
  readonly originalInvoiceNo?: string | null;
  readonly originalInvoiceDate?: string | null;
  readonly cdnReasonCode?: string | null;
  readonly dutyLedgerTaxHeads?: Readonly<Record<string, string>> | null;
  readonly updatePartyMaster?: boolean | null;
  readonly resolutionRemarks?: string | null;
}

// ---------------------------------------------------------------------------
// 3. GSTR-1, GSTR-2B, GSTR-3B & Rel 7.2 One-Click GSTR-9 Annual Return
// ---------------------------------------------------------------------------

export interface Gstr1B2bRowDto {
  readonly voucherId?: string;
  readonly partyGstin: string;
  readonly partyName: string;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly invoiceValue: string;
  readonly placeOfSupply: string;
  readonly reverseCharge?: boolean;
  readonly gstRatePct?: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr1B2clRowDto {
  readonly voucherId?: string;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly invoiceValue: string;
  readonly placeOfSupply: string;
  readonly gstRatePct: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr1B2csRowDto {
  readonly supplyType: string;
  readonly placeOfSupply: string;
  readonly gstRatePct: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr1CdnrRowDto {
  readonly voucherId?: string;
  readonly partyGstin: string;
  readonly partyName?: string;
  readonly noteNumber: string;
  readonly noteDate: string;
  readonly noteType: 'C' | 'D' | string;
  readonly placeOfSupply?: string | null;
  readonly noteValue: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
  readonly originalInvoiceNumber?: string | null;
  readonly originalInvoiceDate?: string | null;
  readonly reasonCode?: string | null;
  readonly gstRatePct?: string | null;
}

export interface Gstr1ExportRowDto {
  readonly voucherId?: string;
  readonly exportType: 'WPAY' | 'WOPAY' | string;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly invoiceValue: string;
  readonly portCode?: string | null;
  readonly shippingBillNo?: string | null;
  readonly shippingBillDate?: string | null;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cessAmount?: string;
}

export interface Gstr1AdvanceRowDto {
  readonly placeOfSupply: string;
  readonly supplyType: string;
  readonly gstRatePct: string;
  readonly advanceAmount: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr1ExemptSummaryRowDto {
  readonly supplyCategory: string;
  readonly nilRatedAmount: string;
  readonly exemptedAmount: string;
  readonly nonGstAmount: string;
}

export interface Gstr1HsnSummaryRowDto {
  readonly hsnSacCode: string;
  readonly description?: string | null;
  readonly uqc?: string;
  readonly uqcCode: string;
  readonly totalQty?: string;
  readonly totalQuantity: string;
  readonly totalValue?: string;
  readonly gstRatePct?: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr1DocSummaryRowDto {
  readonly documentNature: string;
  readonly voucherTypeName?: string;
  readonly baseCategory?: string;
  readonly serialFrom: string;
  readonly serialTo: string;
  readonly totalCount: number;
  readonly cancelledCount: number;
  readonly netIssuedCount: number;
  readonly numberSeriesId?: string | null;
  readonly unusedCount?: number;
}

export interface Gstr1ReportDto {
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly gstRegistrationId?: string | null;
  readonly gstin?: string | null;
  readonly b2b: readonly Gstr1B2bRowDto[];
  readonly b2cl: readonly Gstr1B2clRowDto[];
  readonly b2cs: readonly Gstr1B2csRowDto[];
  readonly cdnr: readonly Gstr1CdnrRowDto[];
  readonly cdnur: readonly Gstr1CdnrRowDto[];
  readonly exp: readonly Gstr1ExportRowDto[];
  readonly at: readonly Gstr1AdvanceRowDto[];
  readonly atadj: readonly Gstr1AdvanceRowDto[];
  readonly exempt: readonly Gstr1ExemptSummaryRowDto[];
  readonly hsnB2b: readonly Gstr1HsnSummaryRowDto[];
  readonly hsnB2c: readonly Gstr1HsnSummaryRowDto[];
  readonly documentSummary: readonly Gstr1DocSummaryRowDto[];
  readonly uncertainCount: number;
  readonly totalTaxableValue: string;
  readonly totalIgst: string;
  readonly totalCgst: string;
  readonly totalSgst: string;
  readonly totalCess: string;
  readonly totalTax: string;
}

// --- GSTR-2B Reconciliation ---

export type Gstr2bMatchStatus =
  | 'MATCHED'
  | 'MISMATCHED'
  | 'AVAILABLE_ONLY_IN_2B'
  | 'AVAILABLE_ONLY_IN_BOOKS';

export interface Gstr2bImportRequest {
  readonly returnPeriod: string;
  readonly gstRegistrationId?: string | null;
  readonly sourceFilename?: string | null;
  readonly toleranceAmount?: string | null;
  readonly gstin?: string | null;
  readonly data?: Record<string, unknown> | null;
  readonly docdata?: Record<string, unknown> | null;
  readonly entries?: readonly Record<string, unknown>[] | null;
}

export interface Gstr2bMatchRequest {
  readonly entryId?: string | null;
  readonly matchedVoucherId?: string | null;
  readonly matchStatus?: Gstr2bMatchStatus | null;
  readonly mismatchReason?: string | null;
  readonly unmatch?: boolean;
}

export interface Gstr2bReconciliationRowDto {
  readonly id: string;
  readonly batchId?: string | null;
  readonly gstRegistrationId?: string | null;
  readonly returnPeriod: string;
  readonly supplierGstin: string;
  readonly supplierName: string;
  readonly docType: string;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly placeOfSupply?: string | null;
  readonly reverseCharge?: boolean;
  readonly itcAvailability?: string | null;
  readonly portalTaxableValue: string;
  readonly portalIgst: string;
  readonly portalCgst: string;
  readonly portalSgst: string;
  readonly portalCess: string;
  readonly portalTotalItc: string;
  readonly booksTaxableValue: string;
  readonly booksIgst: string;
  readonly booksCgst: string;
  readonly booksSgst: string;
  readonly booksCess: string;
  readonly booksTotalItc: string;
  readonly taxDifference: string;
  readonly matchStatus: Gstr2bMatchStatus;
  readonly matchedVoucherId?: string | null;
  readonly matchedVoucherNumber?: string | null;
  readonly mismatchReason?: string | null;
  readonly manualOverride?: boolean;
  readonly versionNo?: number;
}

export interface Gstr2bReconciliationSummaryDto {
  readonly totalRows: number;
  readonly matchedCount: number;
  readonly mismatchedCount: number;
  readonly availableOnlyIn2bCount: number;
  readonly availableOnlyInBooksCount: number;
  readonly portalTotalTaxable: string;
  readonly portalTotalItc: string;
  readonly booksTotalTaxable: string;
  readonly booksTotalItc: string;
  readonly netItcDifference: string;
}

export interface Gstr2bReconciliationResponseDto {
  readonly batchId?: string | null;
  readonly gstRegistrationId?: string | null;
  readonly gstin?: string | null;
  readonly returnPeriod: string;
  readonly toleranceAmount: string;
  readonly summary: Gstr2bReconciliationSummaryDto;
  readonly rows: readonly Gstr2bReconciliationRowDto[];
}

// --- GSTR-3B ---

export interface Gstr3bTaxBucketDto {
  readonly taxableValue?: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
  readonly totalTax: string;
}

export interface Gstr3bTable32RowDto {
  readonly recipientCategory: string;
  readonly placeOfSupply: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
}

export interface Gstr3bTable5ExemptInwardDto {
  readonly compositionExemptNilInterState: string;
  readonly compositionExemptNilIntraState: string;
  readonly nonGstInterState: string;
  readonly nonGstIntraState: string;
}

export interface Gstr3bTable61TaxPaymentRowDto {
  readonly taxHead: string;
  readonly supplyCategory: string;
  readonly taxPayable: string;
  readonly paidThroughIgstItc: string;
  readonly paidThroughCgstItc: string;
  readonly paidThroughSgstItc: string;
  readonly paidThroughCessItc: string;
  readonly paidInCash: string;
  readonly interestAmount: string;
  readonly lateFeeAmount: string;
}

export interface Gstr3bReportDto {
  readonly fromDate?: string;
  readonly toDate?: string;
  readonly returnPeriod?: string;
  readonly gstRegistrationId?: string | null;
  readonly gstin?: string | null;
  readonly outwardTaxable: Gstr3bTaxBucketDto;
  readonly outwardZeroRated?: Gstr3bTaxBucketDto;
  readonly outwardNilExempt?: Gstr3bTaxBucketDto;
  readonly inwardRcm: Gstr3bTaxBucketDto;
  readonly outwardNonGst?: Gstr3bTaxBucketDto;
  readonly eligibleItc: Gstr3bTaxBucketDto;
  readonly itcTable4aBreakdown?: Readonly<Record<string, Gstr3bTaxBucketDto>>;
  readonly itcReversed: Gstr3bTaxBucketDto;
  readonly netTaxPayable: Gstr3bTaxBucketDto;
  readonly imsAcceptedCount?: number;
  readonly imsPendingItcDeferred?: string;
  readonly imsItcReductionTotal?: string;
  readonly uncertainCount?: number;
  readonly table32InterStateUnregistered?: readonly Gstr3bTable32RowDto[];
  readonly table5ExemptNilNonGst?: Gstr3bTable5ExemptInwardDto;
  readonly table61PaymentOfTax?: readonly Gstr3bTable61TaxPaymentRowDto[];
}

// --- GSTR-9 ---

export type Gstr9ExportFormat = 'XLSX' | 'JSON';
export type Gstr9SectionsScope = 'ALL_SECTIONS' | 'HSN_ONLY';

export interface Gstr9TableRowDto {
  readonly tableCode: string;
  readonly description: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
}

export interface Gstr9VarianceRowDto {
  readonly metric: string;
  readonly booksAmount: string;
  readonly gstr1Amount: string;
  readonly gstr3bAmount: string;
  readonly booksVsGstr1Diff: string;
  readonly gstr1VsGstr3bDiff: string;
}

export interface Gstr9ReportDto {
  readonly fiscalYearId: string;
  readonly financialYearLabel?: string;
  readonly gstRegistrationId?: string | null;
  readonly gstin?: string | null;
  readonly sections?: Gstr9SectionsScope | string;
  readonly table4Outward: readonly Gstr9TableRowDto[];
  readonly table5Exempt?: readonly Gstr9TableRowDto[];
  readonly table6ItcAvailed: readonly Gstr9TableRowDto[];
  readonly table7ItcReversed?: readonly Gstr9TableRowDto[];
  readonly table8Reconciliation?: readonly Gstr9TableRowDto[];
  readonly table9TaxPaid?: readonly Gstr9TableRowDto[];
  readonly table10To13PriorFyAmendments?: readonly Gstr9TableRowDto[];
  readonly table14DifferentialTax?: readonly Gstr9TableRowDto[];
  readonly table15DemandsRefunds?: readonly Gstr9TableRowDto[];
  readonly table16CompositionDeemedSupply?: readonly Gstr9TableRowDto[];
  readonly table17HsnOutward: readonly Gstr1HsnSummaryRowDto[];
  readonly table18HsnInward?: readonly Gstr1HsnSummaryRowDto[];
  readonly reconciliationVariance?: readonly Gstr9VarianceRowDto[];
  readonly totalOutwardTaxable: string;
  readonly totalOutwardTax: string;
  readonly totalItcAvailed: string;
  readonly totalItcReversed: string;
  readonly netTaxPayable: string;
  readonly reconciliationDifference: string;
}

// ---------------------------------------------------------------------------
// 4. TallyPrime Rel 7.2 IMS (Invoice Management System) & GSTIN Lookup
// ---------------------------------------------------------------------------

export type ImsActionType = 'ACCEPT' | 'REJECT' | 'PENDING' | 'NO_ACTION';
export type ImsMatchStatus = 'EXACT_MATCH' | 'PARTIAL_MISMATCH' | 'MISSING_IN_BOOKS';
export type ImsDocType =
  | 'B2B'
  | 'B2BA'
  | 'B2BCN'
  | 'B2BDN'
  | 'CDNR'
  | 'CDNRA'
  | 'B2BDNA'
  | 'IMPG'
  | 'IMPGA'
  | 'IMPGSEZ'
  | 'IMPGSEZA';

export interface ImsInvoiceDto {
  readonly id: string;
  readonly gstRegistrationId?: string | null;
  readonly supplierGstin: string;
  readonly supplierName: string;
  readonly docType?: ImsDocType | string;
  readonly imsSection?: string;
  readonly invoiceNumber: string;
  readonly invoiceDate: string;
  readonly placeOfSupplyState?: string | null;
  readonly isRcm?: boolean;
  readonly returnPeriod: string;
  readonly invoiceValue: string;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
  readonly portalItcAmount: string;
  readonly booksVoucherId?: string | null;
  readonly booksInvoiceValue?: string | null;
  readonly booksTaxAmount?: string | null;
  readonly matchStatus: ImsMatchStatus;
  readonly imsStatus: ImsActionType;
  readonly itcReductionAmount: string;
  readonly remarks?: string | null;
  readonly effectiveFilingPeriod?: string | null;
  readonly excludeFromGstr3b?: boolean;
  readonly effectiveGstr2bPeriod?: string | null;
  readonly effectiveGstr3bPeriod?: string | null;
  readonly amendmentOriginalInvoiceNo?: string | null;
  readonly amendmentOriginalInvoiceDate?: string | null;
  readonly versionNo?: number;
}

export interface ImsActionRequest {
  readonly imsInvoiceId: string;
  readonly action: ImsActionType;
  readonly itcReductionAmount?: string;
  readonly remarks?: string | null;
  readonly effectiveFilingPeriod?: string | null;
  readonly excludeFromGstr3b?: boolean | null;
  readonly effectiveGstr2bPeriod?: string | null;
  readonly effectiveGstr3bPeriod?: string | null;
}

export interface ImsBatchActionRequest {
  readonly imsInvoiceIds: readonly string[];
  readonly action: ImsActionType;
  readonly itcReductionAmount?: string;
  readonly remarks?: string | null;
  readonly effectiveFilingPeriod?: string | null;
  readonly excludeFromGstr3b?: boolean | null;
  readonly effectiveGstr2bPeriod?: string | null;
  readonly effectiveGstr3bPeriod?: string | null;
}

export interface ImsBatchActionResponse {
  readonly processedCount: number;
  readonly action: ImsActionType | string;
  readonly effectiveItcDelta: string;
  readonly updatedInvoices: readonly ImsInvoiceDto[];
}

export interface ImsBooksViewRowDto {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly voucherTypeName: string;
  readonly supplierName: string;
  readonly supplierGstin: string;
  readonly supplierInvoiceNo?: string | null;
  readonly supplierInvoiceDate?: string | null;
  readonly taxableValue: string;
  readonly igstAmount: string;
  readonly cgstAmount: string;
  readonly sgstAmount: string;
  readonly cessAmount: string;
  readonly totalTaxAmount: string;
  readonly invoiceValue: string;
  readonly status: string;
}

export interface ImsImportPayload {
  readonly returnPeriod: string;
  readonly gstRegistrationId?: string | null;
  readonly invoices?: readonly Record<string, unknown>[];
  readonly data?: Record<string, unknown> | null;
  readonly docdata?: Record<string, unknown> | null;
  readonly invdata?: Record<string, unknown> | null;
}

export interface GstinLookupRequest {
  readonly gstin: string;
  readonly preferLocalCache?: boolean;
}

export interface GstinLookupResponse {
  readonly gstin: string;
  readonly legalName: string;
  readonly tradeName?: string | null;
  readonly stateCode: string;
  readonly stateName?: string | null;
  readonly registrationType?: string | null;
  readonly status: string;
  readonly source: string;
}

// ---------------------------------------------------------------------------
// 5. e-Invoice & e-Way Bill Registers + Lifecycle Contracts
// ---------------------------------------------------------------------------

export interface EinvoiceGenerateResponse {
  readonly id?: string;
  readonly voucherId: string;
  readonly voucherNumber?: string;
  readonly status: 'GENERATED' | 'CANCELLED' | 'OFFLINE_EXPORTED' | string;
  readonly irn: string;
  readonly ackNo: string;
  readonly ackDate: string;
  readonly signedQrCode?: string | null;
  readonly ewbNo?: string | null;
  readonly sessionValidUntil?: string | null;
}

export interface EinvoiceRegisterRowDto {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly docType: string;
  readonly partyName: string;
  readonly partyGstin: string;
  readonly invoiceValue: string;
  readonly taxableValue: string;
  readonly taxAmount: string;
  readonly gstRegistrationId?: string | null;
  readonly sellerGstin?: string | null;
  readonly ageDays: number;
  readonly daysRemainingIn30DayWindow: number;
  readonly within30DayWindow: boolean;
  readonly windowStatus: string;
  readonly irnStatus: string;
  readonly einvoiceId?: string | null;
  readonly irn?: string | null;
  readonly ackNo?: string | null;
  readonly ackDate?: string | null;
  readonly signedQrCode?: string | null;
  readonly ewbNo?: string | null;
  readonly sourceChannel?: string | null;
  readonly cancelReasonCode?: string | null;
  readonly cancelRemarks?: string | null;
  readonly cancelledAt?: string | null;
}

export interface EinvoiceCancelRequest {
  readonly cancelReasonCode: string;
  readonly cancelRemarks: string;
}

export interface EinvoiceOfflineImportItem {
  readonly voucherId?: string | null;
  readonly voucherNumber?: string | null;
  readonly irn: string;
  readonly ackNo?: string | null;
  readonly ackDate?: string | null;
  readonly signedInvoice?: string | null;
  readonly signedQrCode?: string | null;
  readonly ewbNo?: string | null;
}

export interface EinvoiceOfflineImportRequest {
  readonly sourceFilename?: string | null;
  readonly records?: readonly EinvoiceOfflineImportItem[];
  readonly voucherId?: string | null;
  readonly voucherNumber?: string | null;
  readonly irn?: string | null;
  readonly ackNo?: string | null;
  readonly ackDate?: string | null;
  readonly signedInvoice?: string | null;
  readonly signedQrCode?: string | null;
  readonly ewbNo?: string | null;
}

export interface EwayBillGenerateRequest {
  readonly transporterId?: string | null;
  readonly transporterName?: string | null;
  readonly transportMode: 'ROAD' | 'RAIL' | 'AIR' | 'SHIP';
  readonly distanceKm: number;
  readonly vehicleNo?: string | null;
  readonly vehicleType?: 'R' | 'O' | string | null;
  readonly transportDocNo?: string | null;
  readonly transportDocDate?: string | null;
}

export interface EwayBillGenerateResponse {
  readonly id?: string;
  readonly voucherId: string;
  readonly ewbNo: string;
  readonly ewbDate: string;
  readonly ewbValidUpto: string;
  readonly transportMode?: string;
  readonly distanceKm?: number;
  readonly vehicleNo?: string | null;
  readonly status: string;
  readonly sessionValidUntil?: string | null;
}

export interface EwayBillRegisterRowDto {
  readonly voucherId: string;
  readonly voucherNumber: string;
  readonly voucherDate: string;
  readonly partyName: string;
  readonly partyGstin: string;
  readonly consignmentValue: string;
  readonly gstRegistrationId?: string | null;
  readonly sellerGstin?: string | null;
  readonly ewayBillId?: string | null;
  readonly ewbNo?: string | null;
  readonly ewbDate?: string | null;
  readonly validUpto?: string | null;
  readonly transportMode?: 'ROAD' | 'RAIL' | 'AIR' | 'SHIP' | string | null;
  readonly distanceKm?: number;
  readonly vehicleNo?: string | null;
  readonly vehicleType?: string | null;
  readonly transporterId?: string | null;
  readonly transporterName?: string | null;
  readonly transportDocNo?: string | null;
  readonly transportDocDate?: string | null;
  readonly status: string;
  readonly extendedCount?: number;
  readonly sourceChannel?: string | null;
  readonly partBFromPlace?: string | null;
  readonly partBFromState?: string | null;
  readonly cancelReasonCode?: string | null;
  readonly cancelRemarks?: string | null;
  readonly cancelledAt?: string | null;
}

export interface EwayBillCancelRequest {
  readonly cancelReasonCode: string;
  readonly cancelRemarks: string;
}

export interface EwayBillPartBUpdateRequest {
  readonly transportMode?: 'ROAD' | 'RAIL' | 'AIR' | 'SHIP' | string | null;
  readonly vehicleNo?: string | null;
  readonly vehicleType?: string | null;
  readonly transporterId?: string | null;
  readonly transporterName?: string | null;
  readonly transportDocNo?: string | null;
  readonly transportDocDate?: string | null;
  readonly fromPlace?: string | null;
  readonly fromState?: string | null;
  readonly reasonCode: string;
  readonly remarks?: string | null;
  readonly distanceKm?: number | null;
}

export interface EwayBillExtendRequest {
  readonly remainingDistanceKm: number;
  readonly fromPlace?: string | null;
  readonly fromState?: string | null;
  readonly vehicleNo?: string | null;
  readonly transportMode?: string | null;
  readonly reasonCode: string;
  readonly remarks?: string | null;
  readonly enforce8HourWindow?: boolean;
}

export interface EwayBillOfflineImportItem {
  readonly voucherId?: string | null;
  readonly voucherNumber?: string | null;
  readonly ewbNo: string;
  readonly ewbDate?: string | null;
  readonly validUpto?: string | null;
  readonly transportMode?: string | null;
  readonly distanceKm?: number | null;
  readonly vehicleNo?: string | null;
  readonly vehicleType?: string | null;
  readonly transporterId?: string | null;
  readonly transporterName?: string | null;
  readonly transportDocNo?: string | null;
  readonly transportDocDate?: string | null;
}

export interface EwayBillOfflineImportRequest {
  readonly sourceFilename?: string | null;
  readonly records: readonly EwayBillOfflineImportItem[];
}

// ---------------------------------------------------------------------------
// 6. TDS Form 26Q, TCS Form 27EQ, Challan ITNS 281 & Protean FVU 1.2
// ---------------------------------------------------------------------------

export type TdsQuarter = 'Q1' | 'Q2' | 'Q3' | 'Q4';
export type TdsFormType = '26Q' | '27EQ';
export type TdsFvuFileFormat = 'FVU' | 'TXT';

export interface TdsNatureDto {
  readonly id?: string;
  readonly sectionCode: string;
  readonly paymentCode?: string;
  readonly name?: string;
  readonly description: string;
  readonly singleBillThreshold: string;
  readonly annualAggregateThreshold: string;
  readonly rateIndividualHufPct: string;
  readonly rateOtherDeducteePct: string;
  readonly noPanHigherRatePct: string;
  readonly isTcs?: boolean;
  readonly effectiveFrom?: string | null;
  readonly active?: boolean;
  readonly masterSeqId?: number;
  readonly alterId?: number;
  readonly versionNo?: number;
}

export interface UpsertTdsNatureRequest {
  readonly sectionCode: string;
  readonly paymentCode?: string | null;
  readonly name: string;
  readonly description?: string | null;
  readonly rateIndividualHufPct: string;
  readonly rateOtherDeducteePct: string;
  readonly noPanHigherRatePct: string;
  readonly singleBillThreshold: string;
  readonly annualAggregateThreshold: string;
  readonly isTcs: boolean;
  readonly effectiveFrom: string;
  readonly active?: boolean;
  readonly versionNo?: number;
}

export interface CreateTdsChallanRequest {
  readonly quarter: TdsQuarter;
  readonly fiscalYearId?: string;
  readonly assessmentYear?: string | null;
  readonly sectionCode: string;
  readonly bsrCode: string;
  readonly challanSerialNo: string;
  readonly depositDate: string;
  readonly bankLedgerId?: string | null;
  readonly chequeDdUtrNo?: string | null;
  readonly tdsAmount: string;
  readonly surchargeAmount?: string;
  readonly cessAmount?: string;
  readonly interestAmount?: string;
  readonly feeSec234eAmount?: string;
  readonly otherPenaltyAmount?: string;
  readonly minorHeadCode?: string | null;
  readonly deductionIds?: readonly string[];
}

export interface TdsChallanDto {
  readonly id: string;
  readonly quarter: TdsQuarter;
  readonly assessmentYear?: string | null;
  readonly sectionCode: string;
  readonly bsrCode: string;
  readonly challanSerialNo: string;
  readonly depositDate: string;
  readonly tenderDate?: string | null;
  readonly tdsAmount: string;
  readonly surchargeAmount?: string;
  readonly cessAmount?: string;
  readonly interestAmount?: string;
  readonly feeSec234eAmount?: string;
  readonly otherPenaltyAmount?: string;
  readonly totalAmount: string;
  readonly minorHeadCode?: string | null;
  readonly linkedDeductionCount?: number;
  readonly allocatedAmount?: string;
  readonly unallocatedBalance?: string;
}

export interface MapChallanDeductionsRequest {
  readonly deductionIds: readonly string[];
  readonly replaceExisting?: boolean;
}

export interface TdsDeductionRowDto {
  readonly id?: string;
  readonly voucherId?: string;
  readonly voucherNumber?: string;
  readonly deductionDate: string;
  readonly sectionCode: string;
  readonly paymentCode?: string | null;
  readonly partyLedgerId?: string | null;
  readonly deducteeName: string;
  readonly deducteePan?: string | null;
  readonly deducteePanMasked?: string | null;
  readonly hasValidPan: boolean;
  readonly higherRate206aaApplied: boolean;
  readonly isNoPanHigherRate?: boolean;
  readonly lowerCertNumber?: string | null;
  readonly grossAmount: string;
  readonly grossCreditedAmount?: string;
  readonly tdsRatePct: string;
  readonly appliedRatePct?: string;
  readonly tdsAmount: string;
  readonly totalTaxDeducted?: string;
  readonly challanId?: string | null;
  readonly challanSerialNo?: string | null;
  readonly deductionReasonCode?: string | null;
  readonly isTcs?: boolean;
}

export interface TdsForm26qReportDto {
  readonly quarter: TdsQuarter;
  readonly fiscalYearId: string;
  readonly assessmentYear?: string | null;
  readonly deductions: readonly TdsDeductionRowDto[];
  readonly challans: readonly TdsChallanDto[];
  readonly totalGrossAmount: string;
  readonly totalTdsDeducted: string;
  readonly totalTdsDeposited: string;
  readonly unpaidTdsAmount: string;
}

export interface TdsFvuValidationErrorDto {
  readonly code: string;
  readonly field: string;
  readonly voucherId?: string | null;
  readonly voucherNumber?: string | null;
  readonly message: string;
}

export interface TdsFvuValidationResponseDto {
  readonly valid: boolean;
  readonly errorCount: number;
  readonly errors: readonly TdsFvuValidationErrorDto[];
  readonly warnings: readonly string[];
  readonly fvuVersion: string;
  readonly formType: TdsFormType | string;
  readonly quarter: TdsQuarter | string;
  readonly companyTan?: string | null;
  readonly deductionCount: number;
  readonly mappedDeductionCount: number;
  readonly unmappedDeductionCount: number;
  readonly readyForExport: boolean;
}

// ---------------------------------------------------------------------------
// 7. Immutable MCA Edit Log (`Alt+Q`) & 18-Entity Explorer
// ---------------------------------------------------------------------------

export type EditLogEntityType =
  | 'VOUCHER'
  | 'COMPANY'
  | 'ACCOUNT_GROUP'
  | 'LEDGER'
  | 'VOUCHER_TYPE'
  | 'COST_CATEGORY'
  | 'COST_CENTRE'
  | 'CURRENCY'
  | 'STOCK_GROUP'
  | 'STOCK_CATEGORY'
  | 'STOCK_ITEM'
  | 'UOM'
  | 'GODOWN'
  | 'PRICE_LIST'
  | 'BOM'
  | 'TDS_NATURE'
  | 'GST_REGISTRATION'
  | 'EMPLOYEE';

export const ALL_EDIT_LOG_ENTITY_TYPES: readonly EditLogEntityType[] = Object.freeze([
  'VOUCHER',
  'COMPANY',
  'ACCOUNT_GROUP',
  'LEDGER',
  'VOUCHER_TYPE',
  'COST_CATEGORY',
  'COST_CENTRE',
  'CURRENCY',
  'STOCK_GROUP',
  'STOCK_CATEGORY',
  'STOCK_ITEM',
  'UOM',
  'GODOWN',
  'PRICE_LIST',
  'BOM',
  'TDS_NATURE',
  'GST_REGISTRATION',
  'EMPLOYEE',
]);

export type EditLogOperation =
  | 'CREATE'
  | 'ALTER'
  | 'UPDATE'
  | 'CANCEL'
  | 'DELETE'
  | 'POST'
  | 'APPROVE'
  | 'REJECT'
  | 'MIGRATE_IN';

export interface EditLogChangedFieldDto {
  readonly fieldPath: string;
  readonly beforeValue: unknown;
  readonly afterValue: unknown;
}

export interface EditLogVersionDto {
  readonly id?: string;
  readonly entityType?: EditLogEntityType | string;
  readonly entityId?: string;
  readonly versionNo: number;
  readonly masterId: number;
  readonly alterId: number;
  readonly operation: EditLogOperation | string;
  readonly actorPrincipalId?: string | null;
  readonly actorUsername: string;
  readonly occurredAt: string;
  readonly voucherNumberSnapshot?: string | null;
  readonly voucherDateSnapshot?: string | null;
  readonly canonicalSnapshot: Record<string, unknown> | string;
  readonly changedFields: readonly EditLogChangedFieldDto[];
  readonly snapshotSha256Hex: string;
}

export interface EditLogExplorerItemDto {
  readonly entityType: EditLogEntityType | string;
  readonly entityId: string;
  readonly entityLabel: string;
  readonly voucherNumber?: string | null;
  readonly voucherDate?: string | null;
  readonly versionCount: number;
  readonly latestVersionNo: number;
  readonly masterId: number;
  readonly latestAlterId: number;
  readonly lastOperation: EditLogOperation | string;
  readonly lastActorPrincipalId?: string | null;
  readonly lastActorUsername: string;
  readonly lastOccurredAt: string;
  readonly deleted: boolean;
  readonly cancelled: boolean;
  readonly latestChangedFieldCount: number;
}

export interface EditLogExplorerResponseDto {
  readonly companyId: string;
  readonly totalReturned: number;
  readonly hasMore: boolean;
  readonly nextCursor?: string | null;
  readonly items: readonly EditLogExplorerItemDto[];
}

export interface EditLogExplorerQuery {
  readonly entityType?: string | null;
  readonly operation?: string | null;
  readonly actorId?: string | null;
  readonly fromDate?: string | null;
  readonly toDate?: string | null;
  readonly search?: string | null;
  readonly cursor?: string | null;
  readonly limit?: number;
}

// ---------------------------------------------------------------------------
// 8. Cryptographic MC-AUDIT-2 Verification & Read-Only Forensic Events
// ---------------------------------------------------------------------------

export type AuditChainStatus = 'VALID' | 'SEQUENCE_GAP' | 'BROKEN_LINK' | 'HASH_MISMATCH';

export interface AuditChainVerifyResponseDto {
  readonly verified: boolean;
  readonly checkedEventCount: number;
  readonly tailHashSha256: string;
  readonly verifiedAt: string;
  readonly failureDetail?: string | null;
  readonly failureSequenceNo?: number | null;
  readonly quarantined?: boolean;
  readonly quarantineReason?: string | null;
}

export interface AuditForensicEventDto {
  readonly id: string;
  readonly scopeType: string;
  readonly scopeId?: string | null;
  readonly companyId?: string | null;
  readonly seqNo: number;
  readonly eventType: string;
  readonly actorPrincipalId?: string | null;
  readonly actorKind?: string | null;
  readonly entityType?: string | null;
  readonly entityId?: string | null;
  readonly outcome: string;
  readonly errorCode?: string | null;
  readonly prevHash: string;
  readonly eventHash: string;
  readonly createdAt: string;
  readonly redactedPayload?: unknown;
  readonly chainStatus: AuditChainStatus | string;
}

export interface AuditForensicEventsResponseDto {
  readonly quarantined: boolean;
  readonly quarantineReason?: string | null;
  readonly returnedCount: number;
  readonly events: readonly AuditForensicEventDto[];
}
