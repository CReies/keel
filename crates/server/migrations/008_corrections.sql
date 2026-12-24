-- A proposal can also correct what an earlier one of its conversation already recorded.
-- Empty: it is a new transaction, with the identifier of the proposal.
ALTER TABLE proposals ADD COLUMN transaction_id TEXT;
-- The confirmed proposal it corrects.
ALTER TABLE proposals ADD COLUMN corrects TEXT;
-- Of the transaction: the one it was written for and, once confirmed, the one it left.
ALTER TABLE proposals ADD COLUMN version INTEGER;
-- What the transaction was before, to be able to go back.
ALTER TABLE proposals ADD COLUMN before TEXT;
