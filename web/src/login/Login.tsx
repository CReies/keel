import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { LoginInput } from "../api/types/LoginInput";
import type { SessionStatus } from "../api/types/SessionStatus";
import type { SetupInput } from "../api/types/SetupInput";
import { done } from "../shared/lib/haptics.ts";
import { MIN_PASSWORD, PasswordField } from "../shared/ui/blocks/PasswordField.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";

/** The first time nobody has a password, so there is nothing to choose. */
export function Login({ configured }: { configured: boolean }) {
  const [withCode, setWithCode] = useState(false);
  if (!configured) {
    return (
      <main className="login">
        <h1>Crea tu contraseña</h1>
        <WithCode label="Código de primer uso" help="Está en los registros del servidor: docker compose logs keel" />
      </main>
    );
  }
  return (
    <main className="login">
      {/* Each form enters again: what was written in the other one is not left behind. */}
      <div key={String(withCode)} className="login-step">
        <h1>{withCode ? "Crea tu contraseña" : "Keel"}</h1>
        {withCode ? <WithCode label="Código" help="Te lo da quien administra este Keel. Sirve una sola vez." invited /> : <WithName />}
        <button type="button" className="button quiet other-way" onClick={() => setWithCode(!withCode)}>
          {withCode ? "Ya tengo contraseña" : "Tengo un código"}
        </button>
      </div>
    </main>
  );
}

function WithName() {
  const [name, setName] = useState("");
  const [password, setPassword] = useState("");
  const login = useWrite((d: LoginInput) => request<SessionStatus>("POST", "/session", d));
  function submit(e: FormEvent) {
    e.preventDefault();
    // Once inside this form no longer exists, and `mutate` would not say anything. The form shows its own error.
    void login.mutateAsync({ name, password }).then(done, () => {});
  }
  return (
    <form className="form" onSubmit={submit}>
      <Field label="Usuario">
        {(a) => (
          <input {...a} required name="username" maxLength={40} value={name} autoComplete="username" autoCapitalize="none" spellCheck={false} onChange={(e) => setName(e.target.value)} />
        )}
      </Field>
      <PasswordField label="Contraseña" value={password} onChange={setPassword} />
      {login.isError && (
        <div role="alert">
          <p className="error">{messageOf(login.error)}</p>
          <p className="help">Tu usuario te lo dio quien administra este Keel. Si eres tú y no lo has cambiado, es «admin».</p>
        </div>
      )}
      <button className="button strong" disabled={login.isPending}>
        {login.isPending ? "Entrando…" : "Entrar"}
      </button>
    </form>
  );
}

/** Also for whoever forgot the password: the administrator gives them another code. */
function WithCode({ label, help, invited = false }: { label: string; help: string; invited?: boolean }) {
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const create = useWrite((d: SetupInput) => request<SessionStatus>("POST", "/setup", d));
  const short = password.length > 0 && password.length < MIN_PASSWORD;
  const [submitted, setSubmitted] = useState(false);
  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (password.length < MIN_PASSWORD) return;
    void create.mutateAsync({ code: code.replace(/\s/g, ""), password }).then(
      (s) => {
        done();
        if (s.user) notify(`Para entrar otra vez, tu usuario es «${s.user.name}»`);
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
        label="Contraseña"
        value={password}
        onChange={setPassword}
        fresh
        error={submitted && short ? `Le faltan caracteres: mínimo ${MIN_PASSWORD}.` : undefined}
        help={`Mínimo ${MIN_PASSWORD} caracteres.`}
      />
      {invited && <p className="muted">En Keel nadie más ve tus finanzas, pero quien administra el servidor puede leer sus archivos.</p>}
      {create.isError && (
        <p className="error" role="alert">
          {messageOf(create.error)}
        </p>
      )}
      <button className="button strong" disabled={create.isPending}>
        {create.isPending ? "Entrando…" : "Crear contraseña"}
      </button>
    </form>
  );
}
