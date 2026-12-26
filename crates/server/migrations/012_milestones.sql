-- The stops of a goal before its target: months of expenses in an emergency fund, an amount in
-- any other.
CREATE TABLE goal_milestones (
  goal_id TEXT NOT NULL REFERENCES goals(id) ON DELETE CASCADE,
  value INTEGER NOT NULL CHECK (value > 0),
  PRIMARY KEY (goal_id, value)
) STRICT, WITHOUT ROWID;

-- What is paid each month, with its interest. Empty if the user has not said it.
ALTER TABLE loans ADD COLUMN installment INTEGER CHECK (installment > 0);
