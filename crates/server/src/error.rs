use axum::{
    Json,
    http::StatusCode,
    response::{IntoResponse, Response},
};
use keel_core::{
    money::AmountOutOfRange,
    transaction::{TransactionError, TransactionKind},
};
use serde::Serialize;
use thiserror::Error;
use ts_rs::TS;

pub type ApiResult<T> = Result<T, ApiError>;

/// What the API answers when something fails. The web turns each code into its text.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[serde(tag = "code", rename_all = "snake_case")]
#[ts(export)]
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
    CsvColumnsNotFound,
    ImportNotFound,
    MissingFile,
    MissingSeparator,
    NotActualExport,
    NotCsv,
    SeparatorNotSupported,
    UploadFailed,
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
    FileNotSupported,
    NothingHeard,
    ProposalClosed,
    ProposalExpired,
    ProposalNotFound,
    ProviderNotAllowed,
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
pub enum ApiError {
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

impl IntoResponse for ApiError {
    fn into_response(self) -> Response {
        let (status, code) = match self {
            Self::Invalid(code) => (StatusCode::UNPROCESSABLE_ENTITY, code),
            Self::NoSession => (StatusCode::UNAUTHORIZED, ErrorCode::NoSession),
            Self::Forbidden(code) => (StatusCode::FORBIDDEN, code),
            Self::NotFound(code) => (StatusCode::NOT_FOUND, code),
            Self::Conflict(code) => (StatusCode::CONFLICT, code),
            Self::TooManyAttempts(seconds) => {
                (StatusCode::TOO_MANY_REQUESTS, ErrorCode::TooManyAttempts { seconds })
            }
            Self::Internal(detail) => {
                tracing::error!(%detail, "internal error");
                (StatusCode::INTERNAL_SERVER_ERROR, ErrorCode::Internal)
            }
        };
        (status, Json(code)).into_response()
    }
}

impl From<rusqlite::Error> for ApiError {
    fn from(e: rusqlite::Error) -> Self {
        Self::Internal(e.to_string())
    }
}

impl From<TransactionError> for ApiError {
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

impl From<AmountOutOfRange> for ApiError {
    fn from(_: AmountOutOfRange) -> Self {
        Self::Invalid(ErrorCode::AmountTooLarge)
    }
}

/// `true` if the error comes from a UNIQUE constraint.
pub fn is_duplicate(e: &rusqlite::Error) -> bool {
    matches!(e, rusqlite::Error::SqliteFailure(f, _)
        if f.extended_code.get() == rusqlite::ffi::SQLITE_CONSTRAINT_UNIQUE)
}
