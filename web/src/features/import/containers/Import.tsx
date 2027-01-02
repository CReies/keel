import { Suspense, useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { ParsedStatements } from "../../../api/types/import/ParsedStatements";
import type { PlatformStatements } from "../../../api/types/import/PlatformStatements";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { isLocal } from "../../../shared/lib/edition.ts";
import { newId } from "../../../shared/lib/id.ts";
import { useSession } from "../../session/facades/session.ts";
import { later } from "../../../shared/ui/blocks/later.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { readStatements, isCashew, readFiles, readPdfs, type LoadedFiles } from "../facades/review.ts";
import { ImportHistory } from "./ImportHistory.tsx";
import { ReviewActual } from "./ReviewActual.tsx";
import { ReviewCategories } from "./ReviewCategories.tsx";
import { ReviewCsv } from "./ReviewCsv.tsx";
import { ReviewPlatform } from "./ReviewPlatform.tsx";
import { ReviewStatements } from "./ReviewStatements.tsx";
import { tr } from "../../../shared/language/tr.ts";

const BankNotice = later(() => import("../../plugins/containers/BankNotice.tsx"));

/** What is left to review, in order. */
type ImportPart =
  | { kind: "actual"; id: string; file: File; statements: ParsedStatements }
  | { kind: "statements"; id: string; name: string; statements: ParsedStatements }
  | { kind: "platform"; id: string; platform: PlatformStatements }
  | { kind: "csv"; id: string; name: string; text: string }
  | { kind: "categories"; id: string; name: string; text: string };

type Step =
  | { at: "start"; error?: string; askPlugins?: boolean }
  | { at: "reading"; done: number; total: number }
  | { at: "password"; loaded: LoadedFiles; failed: boolean }
  | { at: "review"; parts: ImportPart[]; unrecognized: string[] };

export default function Import() {
  const [step, setStep] = useState<Step>({ at: "start" });
  const admin = useSession().data?.user?.admin ?? false;
  const onProgress = (done: number, total: number) => setStep({ at: "reading", done, total });
  const fail = (e: unknown) => setStep({ at: "start", error: messageOf(e) });

  async function prepare(loaded: LoadedFiles) {
    const statements: ParsedStatements = loaded.texts.length
      ? await readStatements(loaded.texts)
      : { products: [], platforms: [], unread: [] };
    const parts: ImportPart[] = loaded.csv.map((c) => ({ kind: isCashew(c.text) ? "categories" : "csv", id: newId(), ...c }));
    parts.unshift(...statements.platforms.map((platform) => ({ kind: "platform" as const, id: newId(), platform })));
    if (loaded.actual) parts.unshift({ kind: "actual", id: newId(), file: loaded.actual, statements });
    else if (statements.products.length) {
      parts.unshift({ kind: "statements", id: newId(), name: pluralize(loaded.texts.length, "extracto"), statements });
    }
    const unrecognized = [...loaded.unrecognized, ...statements.unread, ...loaded.locked.map((b) => b.name)];
    if (parts.length) setStep({ at: "review", parts, unrecognized });
    else setStep({ at: "start", ...rejection(statements.unread) });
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
        {tr("Datos")}
      </Link>
      <header className="head">
        <h1>{tr("Importar")}</h1>
        {step.at === "review" && (
          <button type="button" className="button quiet" onClick={() => setStep({ at: "start" })}>
            {tr("Salir")}
          </button>
        )}
      </header>
      {step.at === "start" && (
        <>
          {!isLocal && (
            <Suspense>
              <BankNotice admin={admin} />
            </Suspense>
          )}
          <ChooseFiles error={step.error} onChoose={(a) => void choose(a)} />
          {step.askPlugins && (
            <p>
              <Link href="/plugins">{tr("Ver los plugins")}</Link>
            </p>
          )}
          <ImportHistory />
        </>
      )}
      {step.at === "reading" && (
        <div className="empty" role="status">
          <p>{step.total > 1 ? tr("Leyendo {value} de {total} archivos…", { value: step.done + 1, total: step.total }) : tr("Leyendo el archivo…")}</p>
          <progress max={step.total} value={step.done} aria-label={tr("Archivos leídos")} />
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

/** Why nothing came in. A file that opened and no plugin understood is not a damaged one. */
function rejection(unread: string[]): { error: string; askPlugins?: boolean } {
  if (isLocal) return { error: tr("Ninguno de esos archivos se reconoce. Aquí sirven el ZIP de Actual y archivos CSV.") };
  if (!unread.length) return { error: tr("Ninguno de esos archivos se reconoce. Sirven extractos de los bancos y plataformas que tengas en Plugins, el ZIP de Actual y archivos CSV.") };
  const why = tr("Puede que falte el plugin de ese banco, que haya una versión nueva o que el banco haya cambiado su extracto.");
  const what = unread.length === 1 ? tr("{file} se abrió bien, pero ningún plugin lo entiende.", { file: unread[0]! }) : tr("{n} archivos se abrieron bien, pero ningún plugin los entiende.", { n: unread.length });
  return { error: `${what} ${why}`, askPlugins: true };
}

function Review({ part, remaining, unrecognized, onDone }: { part: ImportPart; remaining: number; unrecognized: string[]; onDone: () => void }) {
  return (
    <>
      {unrecognized.length > 0 && (
        <details className="import-note">
          <summary>{unrecognized.length === 1 ? tr("1 archivo queda por fuera") : tr("{length} archivos quedan por fuera", { length: unrecognized.length })}</summary>
          <ul className="muted">
            {unrecognized.map((a, i) => (
              <li key={i}>{a}</li>
            ))}
          </ul>
        </details>
      )}
      {part.kind === "actual" && <ReviewActual file={part.file} statements={part.statements.products} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "statements" && <ReviewStatements name={part.name} products={part.statements.products} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "platform" && <ReviewPlatform platform={part.platform} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "categories" && <ReviewCategories text={part.text} hasNext={remaining > 0} onDone={onDone} />}
      {part.kind === "csv" && <ReviewCsv name={part.name} text={part.text} hasNext={remaining > 0} onDone={onDone} />}
    </>
  );
}

function ChooseFiles({ error, onChoose }: { error: string | undefined; onChoose: (a: File[]) => void }) {
  return (
    <div className="choose">
      <Field label={tr("Archivos")} error={error} help={isLocal ? tr("El ZIP que exporta Actual y el CSV de cualquier banco: tú dices qué es cada columna. Del CSV de Cashew entran las categorías. Los extractos en PDF todavía no se leen aquí.") : tr("Extractos en PDF de los bancos y plataformas que tengas en Plugins, uno o varios, o todos en un ZIP. También el ZIP que exporta Actual y el CSV de cualquier banco: tú dices qué es cada columna. Del CSV de Cashew entran las categorías.")}>
        {(a) => <input {...a} type="file" multiple accept=".pdf,.zip,.csv,.txt" onChange={(e) => onChoose([...(e.target.files ?? [])])} />}
      </Field>
      <p className="muted">{tr("Verás qué entra antes de guardar nada. Los PDF se abren en este dispositivo.")}</p>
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
      <p>{n === 1 ? tr("{file} pide contraseña.", { file: p.locked[0]! }) : tr("{n} archivos piden contraseña.", { n })}{" "}{tr("Suele ser tu número de documento.")}</p>
      <Field label={tr("Contraseña del PDF")} help={tr("Se usa aquí y no se guarda.")} error={p.failed ? (n === 1 ? tr("No abre con esa contraseña.") : tr("{n} archivos no abren con esa contraseña.", { n })) : undefined}>
        {(a) => <input {...a} type="password" autoComplete="off" autoFocus value={password} onChange={(e) => setPassword(e.target.value)} />}
      </Field>
      <div className="actions">
        <button className="button strong">{tr("Abrir")}</button>
        <button type="button" className="button" onClick={p.onSkip}>
          {n === 1 ? tr("Seguir sin ese archivo") : tr("Seguir sin esos archivos")}
        </button>
      </div>
    </form>
  );
}
