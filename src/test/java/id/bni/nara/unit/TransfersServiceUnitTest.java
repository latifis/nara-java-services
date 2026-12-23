package id.bni.nara.unit;

import id.bni.nara.module.notification.service.NotificationService;

import id.bni.nara.common.constants.ErrorCodeEnum;
import id.bni.nara.common.exception.error.BusinessException;
import id.bni.nara.common.util.WibTimeUtil;
import id.bni.nara.module.accounts.model.constants.AccountStatusEnum;
import id.bni.nara.module.accounts.model.entity.Account;
import id.bni.nara.module.accounts.repository.AccountRepository;
import id.bni.nara.module.auth.model.constants.UserStatusEnum;
import id.bni.nara.module.auth.model.entity.AppUser;
import id.bni.nara.module.auth.repository.AppUserRepository;
import id.bni.nara.module.auth.service.PinVerificationService;
import id.bni.nara.module.gamification.service.QuestSyncService;
import id.bni.nara.module.transactions.model.constants.LedgerCategoryCodeEnum;
import id.bni.nara.module.transactions.model.constants.LedgerEntryCodeEnum;
import id.bni.nara.module.transfers.mapper.TransferMapper;
import id.bni.nara.module.transfers.model.constants.RecipientTabEnum;
import id.bni.nara.module.transfers.model.constants.TransferDraftStateEnum;
import id.bni.nara.module.transfers.model.constants.TransferMethodCodeEnum;
import id.bni.nara.module.transfers.model.constants.TransferStatusEnum;
import id.bni.nara.module.transfers.model.dto.internal.ResolvedTransferDestination;
import id.bni.nara.module.transfers.model.dto.request.SaveRecipientRequest;
import id.bni.nara.module.transfers.model.dto.request.TransferExecuteRequest;
import id.bni.nara.module.transfers.model.dto.request.TransferInquiryRequest;
import id.bni.nara.module.transfers.model.dto.response.BankItemDto;
import id.bni.nara.module.transfers.model.dto.response.SaveRecipientDataDto;
import id.bni.nara.module.transfers.model.dto.response.TransferMethodOptionDto;
import id.bni.nara.module.transfers.model.dto.response.TransferReceiptDataDto;
import id.bni.nara.module.transactions.model.entity.AccountLedgerEntry;
import id.bni.nara.module.transfers.model.entity.Bank;
import id.bni.nara.module.transfers.model.entity.Recipient;
import id.bni.nara.module.transfers.model.entity.Transfer;
import id.bni.nara.module.transfers.model.entity.TransferMethod;
import id.bni.nara.module.transactions.repository.AccountLedgerEntryRepository;
import id.bni.nara.module.transfers.repository.BankRepository;
import id.bni.nara.module.transfers.repository.RecipientRepository;
import id.bni.nara.module.transfers.repository.TransferDraftRepository;
import id.bni.nara.module.transfers.repository.TransferMethodRepository;
import id.bni.nara.module.transfers.repository.TransferRepository;
import id.bni.nara.module.transfers.repository.TransferStatusHistoryRepository;
import id.bni.nara.module.transfers.repository.projection.TransferDraftStateProjection;
import id.bni.nara.module.transfers.repository.projection.TransferReceiptProjection;
import id.bni.nara.module.transfers.service.TransferLedgerService;
import id.bni.nara.module.transfers.service.TransferRecipientService;
import id.bni.nara.module.transfers.service.TransfersService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransfersServiceUnitTest {

    @Mock
    private BankRepository bankRepository;

    @Mock
    private TransferMethodRepository transferMethodRepository;

    @Mock
    private RecipientRepository recipientRepository;

    @Mock
    private TransferDraftRepository transferDraftRepository;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private TransferStatusHistoryRepository transferStatusHistoryRepository;

    @Mock
    private AccountLedgerEntryRepository accountLedgerEntryRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private PinVerificationService pinVerificationService;

    @Mock
    private QuestSyncService questSyncService;

    private TransferRecipientService transferRecipientService;
    private TransfersService transfersService;

    @BeforeEach
    void setUp() {
        TransferMapper transferMapper = new TransferMapper();
        transferRecipientService = new TransferRecipientService(
                bankRepository, recipientRepository, accountRepository, appUserRepository, transferMapper
        );
        TransferLedgerService transferLedgerService = new TransferLedgerService(
                transferStatusHistoryRepository, accountLedgerEntryRepository
        );
        transfersService = new TransfersService(
                bankRepository,
                transferMethodRepository,
                transferDraftRepository,
                transferRepository,
                accountRepository,
                pinVerificationService,
                questSyncService,
                transferRecipientService,
                transferLedgerService,
                transferMapper,
                mock(NotificationService.class)
        );
    }

    @Test
    void recipientTabEnum_resolvesDefaultSavedAndRecent() {
        assertThat(RecipientTabEnum.resolve(null)).isEqualTo(RecipientTabEnum.SAVED);
        assertThat(RecipientTabEnum.resolve("   ")).isEqualTo(RecipientTabEnum.SAVED);
        assertThat(RecipientTabEnum.resolve("SAVED")).isEqualTo(RecipientTabEnum.SAVED);
        assertThat(RecipientTabEnum.resolve("recent")).isEqualTo(RecipientTabEnum.RECENT);
    }

    @Test
    void getSupportedBanks_mapsActiveBanksViaTransferMapper() {
        Bank bni = new Bank();
        bni.setBankCode("009");
        bni.setBankName("PT Bank Negara Indonesia (Persero) Tbk");
        bni.setShortName("BNI");
        bni.setSupportsBiFast(1);

        Bank bca = new Bank();
        bca.setBankCode("014");
        bca.setBankName("PT Bank Central Asia Tbk");
        bca.setShortName("BCA");
        bca.setSupportsBiFast(1);

        when(bankRepository.findByIsActiveOrderByIsHomeBankDescBankNameAsc(1))
                .thenReturn(List.of(bni, bca));

        List<BankItemDto> result = transfersService.getSupportedBanks();

        assertThat(result).containsExactly(
                new BankItemDto("009", "PT Bank Negara Indonesia (Persero) Tbk", "BNI", true),
                new BankItemDto("014", "PT Bank Central Asia Tbk", "BCA", true)
        );
    }

    @Test
    void buildAvailableMethods_excludesInternalForNonHomeBankWithBigDecimalFees() {
        TransferMethod internal = new TransferMethod();
        internal.setMethodCode(TransferMethodCodeEnum.INTERNAL.name());
        internal.setMethodName("Sesama BNI");
        internal.setFeeAmount(BigDecimal.ZERO);

        TransferMethod biFast = new TransferMethod();
        biFast.setMethodCode(TransferMethodCodeEnum.BI_FAST.name());
        biFast.setMethodName("BI-FAST");
        biFast.setFeeAmount(BigDecimal.valueOf(2500L));

        when(transferMethodRepository.findByIsActiveOrderByFeeAmountAsc(1))
                .thenReturn(List.of(internal, biFast));

        List<TransferMethodOptionDto> options = transfersService.buildAvailableMethods(false);

        assertThat(options).hasSize(1);
        assertThat(options.getFirst().code()).isEqualTo("BI_FAST");
        assertThat(options.getFirst().adminFee()).isEqualByComparingTo("2500");
    }

    @Test
    void saveRecipient_updatesExistingAndEnforcesSavedLimit() {
        Bank bca = new Bank();
        bca.setBankCode("014");
        bca.setShortName("BCA");
        bca.setIsActive(1);
        when(bankRepository.findByBankCodeAndIsActive("014", 1)).thenReturn(Optional.of(bca));

        Recipient existing = new Recipient();
        existing.setId("rcp_existing");
        existing.setUserId("usr_01");
        existing.setBankCode("014");
        existing.setAccountNumber("9988776655");
        existing.setIsSaved(0);

        when(recipientRepository.findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
                "usr_01", "014", "9988776655"))
                .thenReturn(Optional.of(existing));

        SaveRecipientDataDto updated = transferRecipientService.saveRecipient(
                "usr_01", new SaveRecipientRequest("BUDI BCA", "014", "9988776655"));

        assertThat(updated.id()).isEqualTo("rcp_existing");
        assertThat(updated.aliasName()).isEqualTo("BUDI BCA");
        assertThat(updated.isSaved()).isTrue();
        verify(recipientRepository).save(existing);

        when(recipientRepository.findByUserIdAndBankCodeAndAccountNumberAndDeletedAtIsNull(
                "usr_01", "014", "1122334455"))
                .thenReturn(Optional.empty());
        when(recipientRepository.countByUserIdAndIsSavedAndDeletedAtIsNull("usr_01", 1))
                .thenReturn(250L);

        assertThatThrownBy(() -> transferRecipientService.saveRecipient(
                "usr_01", new SaveRecipientRequest("LIMIT TEST", "014", "1122334455")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR));
    }

    @Test
    void deleteRecipient_returnsNotFoundForNonOwnerAndSoftDeletesOwnedRecipient() {
        Recipient recipient = new Recipient();
        recipient.setId("rcp_01");
        recipient.setUserId("usr_01");
        when(recipientRepository.findByIdAndUserIdAndDeletedAtIsNull("rcp_01", "usr_other"))
                .thenReturn(Optional.empty());
        when(recipientRepository.findByIdAndUserIdAndDeletedAtIsNull("rcp_01", "usr_01"))
                .thenReturn(Optional.of(recipient));

        assertThatThrownBy(() -> transferRecipientService.deleteRecipient("usr_other", "rcp_01"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.RECIPIENT_NOT_FOUND));

        transferRecipientService.deleteRecipient("usr_01", "rcp_01");

        assertThat(recipient.getDeletedAt()).isNotNull();
        verify(recipientRepository).save(recipient);
    }

    @Test
    void executeTransfer_idempotentReplayReturnsBigDecimalReceiptOrRejectsDifferentAmount() {
        TransferReceiptProjection prev = mock(TransferReceiptProjection.class);
        when(prev.getRefId()).thenReturn("NARA-20261208-000123");
        when(prev.getAmount()).thenReturn(new BigDecimal("100000.00"));
        when(prev.getFeeAmount()).thenReturn(new BigDecimal("2500.00"));
        when(prev.getTotalAmount()).thenReturn(new BigDecimal("102500.00"));
        when(prev.getCreatedAt()).thenReturn(WibTimeUtil.nowWib());
        when(prev.getDestAccountHolderName()).thenReturn("ANDI WIJAYA");
        when(prev.getDestAccountNumber()).thenReturn("880011223344");
        when(prev.getBankName()).thenReturn("CIMB Niaga");
        when(prev.getProductName()).thenReturn("BNI Taplus");
        when(prev.getSourceAccountNumber()).thenReturn("1000000001");
        when(prev.getEffectiveBalance()).thenReturn(new BigDecimal("12397500.00"));

        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-same"))
                .thenReturn(Optional.of(prev));

        TransferExecuteRequest matchingReq = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", BigDecimal.valueOf(100_000L), "BI_FAST", "OTHERS", null, "123456");

        TransferReceiptDataDto replayReceipt = transfersService.executeTransfer(
                "usr_01", "idem-same", matchingReq, "sess_01", "127.0.0.1");

        assertThat(replayReceipt.refId()).isEqualTo("NARA-20261208-000123");
        assertThat(replayReceipt.status()).isEqualTo(TransferStatusEnum.SUCCESS.name());
        assertThat(replayReceipt.totalAmount()).isEqualByComparingTo("102500.00");
        verifyNoInteractions(pinVerificationService);

        TransferExecuteRequest mismatchedReq = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", BigDecimal.valueOf(200_000L), "BI_FAST", "OTHERS", null, "123456");

        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-same", mismatchedReq, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.DUPLICATE_TRANSACTION));
    }

    @Test
    void executeTransfer_happyPathPersistsEntitiesDeductsBalanceAndReturnsBigDecimalReceipt() {
        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-new"))
                .thenReturn(Optional.empty());

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getId()).thenReturn("drf_01");
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getRecipientId()).thenReturn("rcp_01");
        when(draft.getDestBankCode()).thenReturn("022");
        when(draft.getDestAccountNumber()).thenReturn("880011223344");
        when(draft.getDestAccountHolderName()).thenReturn("ANDI WIJAYA");
        when(draft.getBankName()).thenReturn("CIMB Niaga");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(draft.getAmount()).thenReturn(null);
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        OffsetDateTime verifiedAt = WibTimeUtil.nowWib();
        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "sess_01", "drf_01", "127.0.0.1", false))
                .thenReturn(verifiedAt);

        Account source = new Account();
        source.setId("acc_01");
        source.setUserId("usr_01");
        source.setProductName("BNI Taplus");
        source.setAccountNumber("1000000001");
        source.setEffectiveBalance(new BigDecimal("1000000.00"));
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(source));

        TransferMethod biFast = new TransferMethod();
        biFast.setMethodCode(TransferMethodCodeEnum.BI_FAST.name());
        biFast.setFeeAmount(new BigDecimal("2500.00"));
        biFast.setMinAmount(new BigDecimal("10000.00"));
        biFast.setMaxAmount(new BigDecimal("250000000.00"));
        when(transferMethodRepository.findByMethodCodeAndIsActive(TransferMethodCodeEnum.BI_FAST.name(), 1))
                .thenReturn(Optional.of(biFast));

        when(transferRepository.sumSuccessfulAmountBySourceAccountAndPeriod(anyString(), anyString(), any(), any()))
                .thenReturn(BigDecimal.ZERO);

        Recipient recipient = new Recipient();
        recipient.setId("rcp_01");
        recipient.setIsSaved(1);
        when(recipientRepository.findById("rcp_01")).thenReturn(Optional.of(recipient));
        when(transferRepository.saveAndFlush(any(Transfer.class))).thenAnswer(inv -> inv.getArgument(0));

        TransferExecuteRequest request = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", new BigDecimal("100000.00"), "BI_FAST", "OTHERS", "Bayar makan", "123456");

        TransferReceiptDataDto receipt = transfersService.executeTransfer(
                "usr_01", "idem-new", request, "sess_01", "127.0.0.1");

        assertThat(source.getEffectiveBalance()).isEqualByComparingTo("897500.00");
        assertThat(receipt.refId()).matches("^\\d{14}[0-9A-F]{12}$");
        assertThat(receipt.status()).isEqualTo(TransferStatusEnum.SUCCESS.name());
        assertThat(receipt.amount()).isEqualByComparingTo("100000.00");
        assertThat(receipt.adminFee()).isEqualByComparingTo("2500.00");
        assertThat(receipt.totalAmount()).isEqualByComparingTo("102500.00");
        assertThat(receipt.recipient().isSaved()).isTrue();
        assertThat(receipt.sourceAccount().remainingBalance()).isEqualByComparingTo("897500.00");

        ArgumentCaptor<Transfer> transferCaptor = ArgumentCaptor.forClass(Transfer.class);
        verify(transferRepository).saveAndFlush(transferCaptor.capture());
        assertThat(transferCaptor.getValue().getVersion()).isNull();
        assertThat(transferCaptor.getValue().getTotalAmount()).isNull();

        verify(transferStatusHistoryRepository, times(2)).save(any());

        ArgumentCaptor<AccountLedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(AccountLedgerEntry.class);
        verify(accountLedgerEntryRepository, times(2)).save(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getAllValues()).extracting(AccountLedgerEntry::getEntryCode)
                .containsExactly(LedgerEntryCodeEnum.TRANSFER.name(), LedgerEntryCodeEnum.FEE.name());

        verify(questSyncService).syncQuestProgress(
                "usr_01", LedgerCategoryCodeEnum.OUTGOING_TRANSFER.name(), 100_000L);
    }

    @Test
    void executeTransfer_rejectsSourceAccountMismatchAgainstDraftBeforePinVerification() {
        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-src"))
                .thenReturn(Optional.empty());

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(draft.getAmount()).thenReturn(new BigDecimal("100000.00"));
        when(draft.getSourceAccountId()).thenReturn("acc_01");
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        TransferExecuteRequest request = new TransferExecuteRequest(
                "inq_tok_01", "acc_02", new BigDecimal("100000.00"), "BI_FAST", "OTHERS", null, "123456");

        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-src", request, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR));

        verifyNoInteractions(pinVerificationService);
    }

    @Test
    void executeTransfer_rejectsFrozenOrClosedSourceAccount() {
        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-frozen"))
                .thenReturn(Optional.empty());

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getId()).thenReturn("drf_01");
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        TransferMethod biFast = new TransferMethod();
        biFast.setMethodCode(TransferMethodCodeEnum.BI_FAST.name());
        biFast.setFeeAmount(new BigDecimal("2500.00"));
        biFast.setMinAmount(new BigDecimal("10000.00"));
        biFast.setMaxAmount(new BigDecimal("250000000.00"));
        when(transferMethodRepository.findByMethodCodeAndIsActive(TransferMethodCodeEnum.BI_FAST.name(), 1))
                .thenReturn(Optional.of(biFast));

        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "sess_01", "drf_01", "127.0.0.1", false))
                .thenReturn(WibTimeUtil.nowWib());

        Account frozenSource = new Account();
        frozenSource.setId("acc_01");
        frozenSource.setUserId("usr_01");
        frozenSource.setStatus(AccountStatusEnum.FROZEN.name());
        frozenSource.setEffectiveBalance(new BigDecimal("5000000.00"));
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(frozenSource));

        TransferExecuteRequest request = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", new BigDecimal("100000.00"), "BI_FAST", "OTHERS", null, "123456");

        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-frozen", request, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.ACCOUNT_INACTIVE));
    }

    @Test
    void executeTransfer_rejectsAmountOutsideMethodMinAndMaxLimits() {
        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey(anyString(), anyString()))
                .thenReturn(Optional.empty());

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        TransferMethod biFast = new TransferMethod();
        biFast.setMethodCode(TransferMethodCodeEnum.BI_FAST.name());
        biFast.setFeeAmount(new BigDecimal("2500.00"));
        biFast.setMinAmount(new BigDecimal("10000.00"));
        biFast.setMaxAmount(new BigDecimal("250000000.00"));
        when(transferMethodRepository.findByMethodCodeAndIsActive(TransferMethodCodeEnum.BI_FAST.name(), 1))
                .thenReturn(Optional.of(biFast));

        TransferExecuteRequest tooSmallReq = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", new BigDecimal("5000.00"), "BI_FAST", "OTHERS", null, "123456");
        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-min", tooSmallReq, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR));

        TransferExecuteRequest tooLargeReq = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", new BigDecimal("300000000.00"), "BI_FAST", "OTHERS", null, "123456");
        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-max", tooLargeReq, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR));

        verifyNoInteractions(pinVerificationService);
    }

    @Test
    void executeTransfer_rejectsExceedingAccountDailyTransferLimit() {
        when(transferRepository.findExecutedReceiptByUserIdAndIdempotencyKey("usr_01", "idem-limit"))
                .thenReturn(Optional.empty());

        TransferDraftStateProjection draft = mock(TransferDraftStateProjection.class);
        when(draft.getId()).thenReturn("drf_01");
        when(draft.getUserId()).thenReturn("usr_01");
        when(draft.getDraftState()).thenReturn(TransferDraftStateEnum.ACTIVE.name());
        when(transferDraftRepository.findDraftStateByTokenHash(anyString()))
                .thenReturn(Optional.of(draft));

        TransferMethod biFast = new TransferMethod();
        biFast.setMethodCode(TransferMethodCodeEnum.BI_FAST.name());
        biFast.setFeeAmount(new BigDecimal("2500.00"));
        biFast.setMinAmount(new BigDecimal("10000.00"));
        biFast.setMaxAmount(new BigDecimal("250000000.00"));
        when(transferMethodRepository.findByMethodCodeAndIsActive(TransferMethodCodeEnum.BI_FAST.name(), 1))
                .thenReturn(Optional.of(biFast));

        when(pinVerificationService.verifyPinOrThrow("usr_01", "123456", "sess_01", "drf_01", "127.0.0.1", false))
                .thenReturn(WibTimeUtil.nowWib());

        Account source = new Account();
        source.setId("acc_01");
        source.setUserId("usr_01");
        source.setStatus(AccountStatusEnum.ACTIVE.name());
        source.setEffectiveBalance(new BigDecimal("50000000.00"));
        source.setDailyTransferLimit(new BigDecimal("10000000.00"));
        when(accountRepository.findByIdAndUserIdForUpdate("acc_01", "usr_01"))
                .thenReturn(Optional.of(source));

        when(transferRepository.sumSuccessfulAmountBySourceAccountAndPeriod(anyString(), anyString(), any(), any()))
                .thenReturn(new BigDecimal("9500000.00"));

        TransferExecuteRequest request = new TransferExecuteRequest(
                "inq_tok_01", "acc_01", new BigDecimal("1000000.00"), "BI_FAST", "OTHERS", null, "123456");

        assertThatThrownBy(() -> transfersService.executeTransfer(
                "usr_01", "idem-limit", request, "sess_01", "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCodeEnum.VALIDATION_ERROR));
    }

    @Test
    void resolveInquiryDestination_masksInternalProxyMatchHolderNameAndMarksProxy() {
        AppUser targetUser = new AppUser();
        targetUser.setId("usr_02");
        targetUser.setFullName("Dwi Ramadhan");
        targetUser.setStatus(UserStatusEnum.ACTIVE.name());
        when(appUserRepository.findByEmailIgnoreCase("dwi@example.com")).thenReturn(Optional.of(targetUser));

        Account targetAcc = new Account();
        targetAcc.setAccountNumber("1000009999");
        when(accountRepository.findByUserIdAndStatusOrderByIsPrimaryDescAccountNumberAsc(
                "usr_02", AccountStatusEnum.ACTIVE.name()))
                .thenReturn(List.of(targetAcc));

        Bank homeBank = new Bank();
        homeBank.setBankCode("009");
        when(bankRepository.findFirstByIsHomeBankAndIsActive(1, 1)).thenReturn(Optional.of(homeBank));

        ResolvedTransferDestination destination = transferRecipientService.resolveInquiryDestination(
                "usr_01",
                new TransferInquiryRequest("PROXY", null, null, "dwi@example.com", "INTERNAL")
        );

        assertThat(destination.bankCode()).isEqualTo("009");
        assertThat(destination.accountNumber()).isEqualTo("1000009999");
        assertThat(destination.holderName()).isEqualTo("D** R*******");
        assertThat(destination.proxyInternalMatch()).isTrue();
    }
}
