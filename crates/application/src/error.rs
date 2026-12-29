use keel_domain::money::AmountOutOfRange;
use keel_domain::transactions::{TransactionError, TransactionKind};
use serde::Serialize;
use thiserror::Error;
use ts_rs::TS;

pub type AppResult<T> = Result<T, AppError>;

/// What the API answers when something fails. The web turns each code into its text.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[serde(tag = "code", rename_all = "snake_case")]
#[ts(export, export_to = "shared/")]
pub enum ErrorCode {
    // Session and users.
    AdminOnly,
    NoSession,
    OtherSite,
    /// The session is not of the user the device was showing.
    OtherUser,
    PasswordNotSet,
    PasswordTooShort {
        min: usize,
    },
    TooManyAttempts {
        seconds: i64,
    },
    UserInactive,
    UserNameTaken,
    UserNotFound,
    WrongPassword,
    WrongSetupCode,
    // Accounts and closings.
    AccountArchived,
    AccountChanged,
    AccountHasBalance,
    AccountNameTaken,
    AccountNotFound,
    DifferenceRemains,
    FutureClosing,
    // Investments.
    AccountHasInvestments,
    AssetHasOperations,
    AssetNameTaken,
    AssetNotFound,
    CdtClosed,
    CdtHasPayments,
    CdtNotFound,
    CdtPaymentNotPending,
    CdtPaymentsPending,
    CdtRenewed,
    FutureInvestment,
    InvalidCdtTerms,
    InvalidOperation,
    InvalidPrice,
    InvalidTax,
    InvestmentChanged,
    MoneyAlreadyRecorded {
        date: String,
    },
    NotAnInvestment,
    NotEnoughUnits {
        date: String,
    },
    PricesUnavailable,
    // Cards.
    CardNotConfigured,
    FutureStatement,
    InvalidCardTerms,
    InvalidInstallments,
    InvalidStatement,
    NotACard,
    OnlyLastFourDigits,
    PaymentDateOutOfRange,
    PurchaseNotFound,
    StatementImported,
    StatementNotFound,
    // Goals and budgets.
    BudgetExceedsParent,
    EmergencyFundExists,
    GoalChanged,
    GoalClosed,
    GoalNotFound,
    /// The account does not have that much without a goal.
    GoalOverAssigned {
        account: String,
    },
    InvalidGoal,
    // Loans.
    InvalidLoan,
    LoanChanged,
    LoanCurrency,
    LoanHasMovements,
    LoanMoneyRecorded {
        date: String,
    },
    LoanNotFound,
    LoanOverpaid,
    LoanPending,
    // Categories.
    CategoryMismatch {
        category: String,
        kind: TransactionKind,
    },
    CategoryHasChildren,
    CategoryNameTaken,
    CategoryNotAllowed,
    CategoryNotFound,
    InvalidParentCategory,
    SystemCategory,
    // Schedules.
    CardPaymentScheduled,
    InvalidRecurrence,
    OccurrenceNotFound,
    OccurrenceResolved,
    PriceDateTaken,
    ScheduleChanged,
    ScheduleCurrency,
    ScheduleHasHistory,
    ScheduleNotFound,
    ScheduleStart,
    TransactionDoesNotMatch,
    TransactionLinked,
    // Transactions.
    AmountNotPositive,
    AmountTooLarge,
    AmountsMismatch,
    BatchSize,
    MissingTarget,
    MissingTargetAmount,
    OpeningCannotConvert,
    OpeningNeedsAccount,
    SameAccount,
    SplitNotAllowed,
    SplitsMismatch,
    TagTooLong,
    TargetNotAllowed,
    TextTooLong,
    TooManyTags,
    TransactionAlreadySaved,
    TransactionChanged,
    TransactionNotFound,
    ZeroAdjustment,
    ZeroSplit,
    // Files.
    FileNotFound,
    FileTooLarge,
    TooManyFiles,
    // Imports.
    AccountWithoutTransactions {
        name: String,
    },
    ActualTooLarge,
    TooManyRows,
    CsvColumnsNotFound,
    ImportNotFound,
    MissingFile,
    MissingSeparator,
    NotActualExport,
    NotCsv,
    SeparatorNotSupported,
    UploadFailed,
    // Plugins.
    /// It wants something from outside the file it is given.
    PluginAsksForMore,
    PluginDamaged,
    /// It is opened where files are read, and it reads none. It does not say what it is: whoever has not found
    /// the companions does not know that there are.
    PluginReadsNothing,
    /// It is not the one that the official list says.
    PluginChanged,
    /// The site of its prices wants one and nobody typed it.
    PluginKeyMissing,
    PluginKeyRejected,
    PluginListUnavailable,
    /// It was made for a newer Keel.
    PluginNeedsUpdate,
    /// Whoever installs it has not seen that it asks these.
    PluginNewSites {
        sites: Vec<String>,
    },
    PluginNotFound,
    /// Another one already reads one of its products.
    PluginProductTaken {
        plugin: String,
    },
    // Companions.
    CompanionExpected,
    CompanionNotFound,
    TooManyCompanions {
        max: usize,
    },
    /// The site answers in another one.
    QuoteCurrency {
        currency: String,
    },
    /// The site does not know that code.
    QuoteNotFound,
    // Assistant.
    AssistantBusy,
    AssistantInterrupted,
    AssistantKeyRejected,
    AssistantLimit,
    AssistantModelNotFound,
    AssistantNoCredit,
    AssistantNoPhotos,
    AssistantNoVoice,
    AssistantNotAccepted,
    AssistantOff,
    AssistantRefused,
    AssistantUnavailable,
    ConversationNotFound,
    DiscordOff,
    DiscordTokenRejected,
    DiscordUnavailable,
    TelegramOff,
    TelegramTokenRejected,
    TelegramUnavailable,
    FileNotSupported,
    NothingHeard,
    ProposalClosed,
    ProposalExpired,
    ProposalNotFound,
    ProviderNotAllowed,
    ServiceNotLocal,
    VoiceKeyMissing,
    // General.
    BackupNotFound,
    DateOutOfRange,
    FutureDate,
    Internal,
    InvalidData,
    InvalidDate,
    InvalidId,
    InvalidPage,
    NameLength,
    RouteNotFound,
}

#[derive(Debug, Error)]
pub enum AppError {
    #[error("invalid: {0:?}")]
    Invalid(ErrorCode),
    #[error("no session")]
    NoSession,
    #[error("forbidden: {0:?}")]
    Forbidden(ErrorCode),
    #[error("not found: {0:?}")]
    NotFound(ErrorCode),
    #[error("conflict: {0:?}")]
    Conflict(ErrorCode),
    #[error("too many attempts: {0} seconds left")]
    TooManyAttempts(i64),
    #[error("internal error: {0}")]
    Internal(String),
}

impl From<TransactionError> for AppError {
    fn from(e: TransactionError) -> Self {
        Self::Invalid(match e {
            TransactionError::AmountNotPositive => ErrorCode::AmountNotPositive,
            TransactionError::ZeroAdjustment => ErrorCode::ZeroAdjustment,
            TransactionError::AmountTooLarge => ErrorCode::AmountTooLarge,
            TransactionError::SplitNotAllowed => ErrorCode::SplitNotAllowed,
            TransactionError::ZeroSplit => ErrorCode::ZeroSplit,
            TransactionError::SplitsMismatch => ErrorCode::SplitsMismatch,
            TransactionError::MissingTarget => ErrorCode::MissingTarget,
            TransactionError::TargetNotAllowed => ErrorCode::TargetNotAllowed,
            TransactionError::SameAccount => ErrorCode::SameAccount,
            TransactionError::MissingTargetAmount => ErrorCode::MissingTargetAmount,
            TransactionError::AmountsMismatch => ErrorCode::AmountsMismatch,
        })
    }
}

impl From<AmountOutOfRange> for AppError {
    fn from(_: AmountOutOfRange) -> Self {
        Self::Invalid(ErrorCode::AmountTooLarge)
    }
}
