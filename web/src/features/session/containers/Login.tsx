import { useSignIn, useSetUp } from "../facades/session.ts";
import { useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { done } from "../../../shared/lib/device/haptics.ts";
import { MIN_PASSWORD, PasswordField } from "../../../shared/ui/blocks/PasswordField.tsx";
import { notify } from "../../../shared/lib/toasts.ts";
import { LanguageSelect } from "../../language/containers/LanguageSettings.tsx";
import { speak } from "../../../shared/language/current.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { tr } from "../../../shared/language/tr.ts";

/** The first time nobody has a password, so there is nothing to choose. */
export function Login({ configured }: { configured: boolean }) {
  const [withCode, setWithCode] = useState(false);
  if (!configured) {
    return (
      <main className="login">
        <h1>{tr("Crea tu contraseña")}</h1>
        <WithCode label={tr("Código de primer uso")} help={tr("Está en los registros del servidor: docker compose logs keel")} />
        <LanguageSelect label={tr("Idioma")} onChoose={speak} />
      </main>
    );
  }
  return (
    <main className="login">
      {/* Each form enters again: what was written in the other one is not left behind. */}
      <div key={String(withCode)} className="login-step">
        <h1>{withCode ? tr("Crea tu contraseña") : tr("Keel")}</h1>
        {withCode ? <WithCode label={tr("Código")} help={tr("Te lo da quien administra este Keel. Sirve una sola vez.")} invited /> : <WithName />}
        <button type="button" className="button quiet other-way" onClick={() => setWithCode(!withCode)}>
          {withCode ? tr("Ya tengo contraseña") : tr("Tengo un código")}
        </button>
        <LanguageSelect label={tr("Idioma")} onChoose={speak} />
      </div>
    </main>
  );
}

function WithName() {
  const [name, setName] = useState("");
  const [password, setPassword] = useState("");
  const login = useSignIn();
  function submit(e: FormEvent) {
    e.preventDefault();
    // Once inside this form no longer exists, and `mutate` would not say anything. The form shows its own error.
    void login.mutateAsync({ name, password }).then(done, () => {});
  }
  return (
    <form className="form" onSubmit={submit}>
      <Field label={tr("Usuario")}>
        {(a) => (
          <input {...a} required name="username" maxLength={40} value={name} autoComplete="username" autoCapitalize="none" spellCheck={false} onChange={(e) => setName(e.target.value)} />
        )}
      </Field>
      <PasswordField label={tr("Contraseña")} value={password} onChange={setPassword} />
      {login.isError && (
        <div role="alert">
          <p className="error">{messageOf(login.error)}</p>
          <p className="help">{tr("Tu usuario te lo dio quien administra este Keel. Si eres tú y no lo has cambiado, es «admin».")}</p>
        </div>
      )}
      <button className="button strong" disabled={login.isPending}>
        {login.isPending ? tr("Entrando…") : tr("Entrar")}
      </button>
    </form>
  );
}

/** Also for whoever forgot the password: the administrator gives them another code. */
function WithCode({ label, help, invited = false }: { label: string; help: string; invited?: boolean }) {
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const create = useSetUp();
  const short = password.length > 0 && password.length < MIN_PASSWORD;
  const [submitted, setSubmitted] = useState(false);
  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (password.length < MIN_PASSWORD) return;
    void create.mutateAsync({ code: code.replace(/\s/g, ""), password }).then(
      (s) => {
        done();
        if (s.user) notify(tr("Para entrar otra vez, tu usuario es «{name}»", { name: s.user.name }));
      },
      () => {},
    );
  }
  return (
    <form className="form" onSubmit={submit}>
      <Field label={label} help={help}>
        {(a) => <input {...a} required className="code-input" value={code} autoComplete="one-time-code" autoCapitalize="none" spellCheck={false} onChange={(e) => setCode(e.target.value)} />}
      </Field>
      <PasswordField
        label={tr("Contraseña")}
        value={password}
        onChange={setPassword}
        fresh
        error={submitted && short ? tr("Le faltan caracteres: mínimo {MIN_PASSWORD}.", { MIN_PASSWORD }) : undefined}
        help={tr("Mínimo {MIN_PASSWORD} caracteres.", { MIN_PASSWORD })}
      />
      {invited && <p className="muted">{tr("En Keel nadie más ve tus finanzas, pero quien administra el servidor puede leer sus archivos.")}</p>}
      {create.isError && (
        <p className="error" role="alert">
          {messageOf(create.error)}
        </p>
      )}
      <button className="button strong" disabled={create.isPending}>
        {create.isPending ? tr("Entrando…") : tr("Crear contraseña")}
      </button>
    </form>
  );
}
