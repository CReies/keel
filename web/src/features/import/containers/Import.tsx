import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Suspense, useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useImports } from "../facades/imports.ts";
import type { ParsedStatements } from "../../../api/types/ParsedStatements";
import type { ImportRecord } from "../../../api/types/ImportRecord";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { pluralize } from "../../../shared/lib/money.ts";
import { dayOf } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { useSession } from "../../session/facades/session.ts";
import { later } from "../../../shared/ui/blocks/later.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { readStatements, useUndoImport, isCashew, readFiles, readPdfs, type LoadedFiles } from "../facades/review.ts";
import { ReviewActual } from "./ReviewActual.tsx";
import { ReviewCategories } from "./ReviewCategories.tsx";
import { ReviewCsv } from "./ReviewCsv.tsx";
import { ReviewStatements } from "./ReviewStatements.tsx";

const BankNotice = later(() => import("../../plugins/containers/BankNotice.tsx"));

/** What is left to review, in order. */
type ImportPart =
  | { kind: "actual"; id: string; file: File; statements: ParsedStatements }
  | { kind: "statements"; id: string; name: string; statements: ParsedStatements }
  | { kind: "csv"; id: string; name: string; text: string }
  | { kind: "categories"; id: string; name: string; text: string };

type Step =
  | { at: "start"; error?: string }
  | { at: "reading"; done: number; total: number }
  | { at: "password"; loaded: LoadedFiles; failed: boolean }
  | { at: "review"; parts: ImportPart[]; unrecognized: string[] };

export function Import() {
  const [step, setStep] = useState<Step>({ at: "start" });
  const admin = useSession().data?.user?.admin ?? false;
  const onProgress = (done: number, total: number) => setStep({ at: "reading", done, total });
  const fail = (e: unknown) => setStep({ at: "start", error: messageOf(e) });

  async function prepare(loaded: LoadedFiles) {
    const statements: ParsedStatements = loaded.texts.length
      ? await readStatements(loaded.texts)
      : { products: [], unread: [] };
    const parts: ImportPart[] = loaded.csv.map((c) => ({ kind: isCashew(c.text) ? "categories" : "csv", id: newId(), ...c }));
    if (loaded.actual) parts.unshift({ kind: "actual", id: newId(), file: loaded.actual, statements });
    else if (statements.products.length) {
      parts.unshift({ kind: "statements", id: newId(), name: pluralize(loaded.texts.length, "extracto"), statements });
    }
    const unrecognized = [...loaded.unrecognized, ...statements.unread, ...loaded.locked.map((b) => b.name)];
    if (parts.length) setStep({ at: "review", parts, unrecognized });
    else setStep({ at: "start", error: "Ninguno de esos archivos se reconoce. Sirven extractos de los bancos que tengas en Plugins, el ZIP de Actual y archivos CSV." });
  }

  async function choose(files: File[]) {
    if (!files.length) return;
    onProgress(0, files.length);
    try {
      const loaded = await readFiles(files, onProgress);
      if (loaded.locked.length) setStep({ at: "password", loaded, failed: false });
      else await prepare(loaded);
    } catch (e) {
      fail(e);
    }
  }

  async function unlock(previous: LoadedFiles, password: string) {
    const loaded = { ...previous, texts: [...previous.texts], unrecognized: [...previous.unrecognized], locked: [] };
    onProgress(0, previous.locked.length);
    try {
      await readPdfs(previous.locked, loaded, password, onProgress);
      if (loaded.locked.length) setStep({ at: "password", loaded, failed: true });
      else await prepare(loaded);
    } catch (e) {
      fail(e);
    }
  }

  const advance = (finished: ImportPart[]) =>
    setStep((p) => {
      if (p.at !== "review") return p;
      const parts = p.parts.filter((x) => !finished.includes(x));
      return parts.length ? { ...p, parts, unrecognized: [] } : { at: "start" };
    });

  return (
    <>
      <Link className="back" href="/datos">
        Datos
      </Link>
      <header className="head">
        <h1>Importar</h1>
        {step.at === "review" && (
          <button type="button" className="button quiet" onClick={() => setStep({ at: "start" })}>
            Salir
          </button>
        )}
      </header>
      {step.at === "start" && (
        <>
          <Suspense>
            <BankNotice admin={admin} />
          </Suspense>
          <ChooseFiles error={step.error} onChoose={(a) => void choose(a)} />
          <ImportHistory />
        </>
      )}
      {step.at === "reading" && (
        <div className="empty" role="status">
          <p>{step.total > 1 ? `Leyendo ${step.done + 1} de ${step.total} archivos…` : "Leyendo el archivo…"}</p>
          <progress max={step.total} value={step.done} aria-label="Archivos leídos" />
        </div>
      )}
      {step.at === "password" && (
        <AskPassword
          locked={step.loaded.locked.map((b) => b.name)}
          failed={step.failed}
          onOpen={(password) => void unlock(step.loaded, password)}
          onSkip={() => void prepare(step.loaded).catch(fail)}
        />
      )}
      {step.at === "review" && <Review key={step.parts[0]!.id} part={step.parts[0]!} remaining={step.parts.length - 1} unrecognized={step.unrecognized} onDone={() => advance([step.parts[0]!])} />}
    </>
  );
}

function Review({ part, remaining, unrecognized, onDone }: { part: ImportPart; remaining: number; unrecognized: string[]; onDone: () => void }) {
  return (
    <>
      {unrecognized.length > 0 && (
        <details className="import-note">
          <summary>{unrecognized.length === 1 ? "1 archivo queda por fuera" : `${unrecognized.length} archivos quedan por fuera`}</summary>
          <ul className="muted">
            {unrecognized.map((a, i) => (
              <li key={i}>{a}</li>
            ))}
          </ul>
        </details>
      )}
      {part.kind === "actual" && <ReviewActual file={part.file} statements={part.statements.products} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "statements" && <ReviewStatements name={part.name} products={part.statements.products} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "categories" && <ReviewCategories text={part.text} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "csv" && <ReviewCsv name={part.name} text={part.text} hasNext={remaining > 0} onDone={onDone} />}
    </>
  );
}

function ChooseFiles({ error, onChoose }: { error: string | undefined; onChoose: (a: File[]) => void }) {
  return (
    <div className="choose">
      <Field label="Archivos" error={error} help="Extractos en PDF de los bancos que tengas en Plugins, uno o varios, o todos en un ZIP. También el ZIP que exporta Actual y el CSV de cualquier banco: tú dices qué es cada columna. Del CSV de Cashew entran las categorías.">
        {(a) => <input {...a} type="file" multiple accept=".pdf,.zip,.csv,.txt" onChange={(e) => onChoose([...(e.target.files ?? [])])} />}
      </Field>
      <p className="muted">Verás qué entra antes de guardar nada. Los PDF se abren en este dispositivo.</p>
    </div>
  );
}

function AskPassword(p: { locked: string[]; failed: boolean; onOpen: (password: string) => void; onSkip: () => void }) {
  const [password, setPassword] = useState("");
  const n = p.locked.length;
  function submit(e: FormEvent) {
    e.preventDefault();
    if (password) p.onOpen(password);
  }
  return (
    <form className="form choose" onSubmit={submit}>
      <p>{n === 1 ? `${p.locked[0]} pide contraseña.` : `${n} archivos piden contraseña.`} Suele ser tu número de documento.</p>
      <Field label="Contraseña del PDF" help="Se usa aquí y no se guarda." error={p.failed ? (n === 1 ? "No abre con esa contraseña." : `${n} archivos no abren con esa contraseña.`) : undefined}>
        {(a) => <input {...a} type="password" autoComplete="off" autoFocus value={password} onChange={(e) => setPassword(e.target.value)} />}
      </Field>
      <div className="actions">
        <button className="button strong">Abrir</button>
        <button type="button" className="button" onClick={p.onSkip}>
          {n === 1 ? "Seguir sin ese archivo" : "Seguir sin esos archivos"}
        </button>
      </div>
    </form>
  );
}

function ImportHistory() {
  const q = useImports();
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data.length) return null;
  return (
    <section className="history">
      <h2>Importaciones anteriores</h2>
      <ul>
        {q.data.map((i) => (
          <PastImport key={i.id} i={i} />
        ))}
      </ul>
    </section>
  );
}

function PastImport({ i }: { i: ImportRecord }) {
  const [confirming, setConfirming] = useState(false);
  const undo = useUndoImport(i.id);
  const howMany = pluralize(i.transactions, "movimiento");
  return (
    <li className="line">
      <span>
        {i.file}
        <span className="status muted">
          <Day date={dayOf(i.created_at)} />. {i.undone ? "Deshecha." : i.transactions ? `Creó ${howMany}.` : "No creó movimientos."}
        </span>
      </span>
      {!i.undone && !confirming && (
        <button type="button" className="button quiet" aria-label={`Deshacer la importación de ${i.file}`} onClick={() => setConfirming(true)}>
          Deshacer
        </button>
      )}
      {confirming && !i.undone && (
        <div className="confirm">
          <p>{i.transactions ? `Se eliminan ${howMany}` : "Se quita"} y todo lo que creó esta importación. Antes se guarda una copia.</p>
          <div className="actions">
            <button
              type="button"
              className="button danger"
              disabled={undo.isPending}
              onClick={() =>
                undo.mutate(undefined, {
                  onSuccess: (d) => notify(d.kept.length ? `Importación deshecha. Quedan en uso: ${d.kept.join(", ")}` : "Importación deshecha"),
                  onError: notifyError,
                })
              }
            >
              {undo.isPending ? "Deshaciendo…" : "Deshacer importación"}
            </button>
            <button type="button" className="button" onClick={() => setConfirming(false)}>
              Conservar
            </button>
          </div>
        </div>
      )}
    </li>
  );
}
