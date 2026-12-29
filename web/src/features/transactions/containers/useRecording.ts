import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import type { Transaction } from "../../../api/types/Transaction";
import { newId } from "../../../shared/lib/id.ts";
import { useRoomy, useWide } from "../../../shared/lib/media.ts";
import { holdLeaving, usePath } from "../../../shared/lib/route.ts";
import type { Draft } from "./useRecordForm.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What the form has open. The key starts it over, and is the id of what gets recorded. */
export interface Recorded {
  key: string;
  tx?: Transaction | undefined;
  draft?: Draft | undefined;
  proposal?: boolean;
}

/**
 * The form of the transactions: what it has and where it is. Over the page or, when there is room, beside the
 * list of transactions and the chat. There it never goes away: with none chosen, it records a new one.
 */
export function useRecording() {
  const path = usePath();
  const wide = useWide();
  const roomy = useRoomy();
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<Recorded>({ key: "" });
  const [blank, setBlank] = useState<Recorded>(() => ({ key: newId() }));
  const [dirty, setDirty] = useState(false);
  /** What is waiting for an answer about the changes that were not saved. */
  const [asking, setAsking] = useState<() => void>();
  const amount = useRef<HTMLInputElement>(null);
  /** Whether what is about to be shown is to be written, and not only looked at. */
  const entering = useRef(false);
  const from = useRef<Element>(null);

  // With something half written it stays where it is, although the window changes: moving it would start it over.
  const [beside, setBeside] = useState(roomy);
  if (!dirty && beside !== roomy) setBeside(roomy);
  const docked = wide && beside && (path === "/movimientos" || path === "/banker");

  const attempt = useCallback((go: () => void) => (docked && dirty ? setAsking(() => go) : go()), [docked, dirty]);

  const show = useCallback((next: Recorded) => {
    setCurrent(next);
    setOpen(true);
  }, []);

  function recordNow(tx?: Transaction, draft?: Draft, proposal = false) {
    const enter = () => {
      entering.current = docked;
    };
    if (docked && !tx && !draft) {
      if (!open) return amount.current?.focus();
      return attempt(() => {
        enter();
        setOpen(false);
      });
    }
    from.current = document.activeElement;
    attempt(() => {
      enter();
      show({ key: newId(), tx, draft, proposal });
    });
  }
  // Every page has it: if it changed when the form opens, all of the page would be drawn again.
  const latest = useRef(recordNow);
  useEffect(() => {
    latest.current = recordNow;
  });
  const record = useCallback((...what: Parameters<typeof recordNow>) => latest.current(...what), []);

  /** Beside the list, without leaving it. */
  const look = (tx: Transaction) => {
    if (open && current.tx?.id === tx.id) return;
    from.current = document.activeElement;
    attempt(() => show({ key: newId(), tx }));
  };

  const close = useCallback(() => {
    setOpen(false);
    if (docked && from.current instanceof HTMLElement) from.current.focus();
  }, [docked]);

  /** Saved or deleted. After recording a new one beside the page, the next one can be written. */
  const finish = () => {
    setAsking(undefined);
    if (open) return close();
    entering.current = true;
    setBlank({ key: newId() });
  };

  const keep = useCallback(() => {
    setAsking(undefined);
    amount.current?.focus();
  }, []);

  const discard = () => {
    setAsking(undefined);
    setDirty(false);
    setBlank({ key: newId() });
    asking?.();
  };

  useEffect(() => {
    if (!entering.current) return;
    entering.current = false;
    amount.current?.focus();
  });

  /** What the list has now: it may have changed elsewhere. What was written here is not touched. */
  const follow = useCallback(
    (tx: Transaction) => {
      if (!dirty && tx.id === current.tx?.id && tx.version !== current.tx.version) show({ key: newId(), tx });
    },
    [dirty, current, show],
  );

  // Another page takes it away.
  useEffect(() => {
    if (!docked) return;
    const leave = () => {
      setAsking(undefined);
      setOpen(false);
    };
    addEventListener("popstate", leave);
    const release = holdLeaving((go) => {
      if (!dirty) leave();
      else
        setAsking(() => () => {
          leave();
          go();
        });
      return dirty;
    });
    return () => {
      removeEventListener("popstate", leave);
      release();
    };
  }, [docked, dirty]);

  useEffect(() => {
    if (!docked || !(open || asking)) return;
    function onKey(e: KeyboardEvent) {
      if (e.key !== "Escape" || e.defaultPrevented || (e.target as HTMLElement).closest("[role=dialog]")) return;
      if (asking) keep();
      else attempt(close);
    }
    addEventListener("keydown", onKey);
    return () => removeEventListener("keydown", onKey);
  }, [docked, open, asking, keep, attempt, close]);

  return {
    docked, open, dirty, setDirty, amount, record, look, follow, close, finish, keep, discard,
    asking: asking !== undefined,
    shown: docked && !open ? blank : current,
    /** The one that is open beside the page. */
    beside: docked && open ? current.tx : undefined,
    onClose: () => attempt(close),
  };
}

export type Recording = ReturnType<typeof useRecording>;
export const RecordingContext = createContext<Recording | null>(null);

/** The form of the transactions, for the pages that have it beside them. */
export function useRecordingBeside() {
  const recording = useContext(RecordingContext);
  if (!recording) throw new Error(tr("There is no RecordProvider"));
  return recording;
}
