import { useState, type FormEvent } from "react";
import { messageOf, request } from "../api/client.ts";
import { useWrite } from "../api/queries.ts";
import type { SessionStatus } from "../api/types/SessionStatus";
import { Field } from "../shared/ui.tsx";

export function Login({ configured }: { configured: boolean }) {
  const [password, setPassword] = useState("");
  const [code, setCode] = useState("");
  const [visible, setVisible] = useState(false);
  const login = useWrite(() =>
    configured ? request<SessionStatus>("POST", "/session", { password }) : request<SessionStatus>("POST", "/setup", { code, password }),
  );
  function submit(e: FormEvent) {
    e.preventDefault();
    login.mutate();
  }
  return (
    <main className="login">
      <h1>{configured ? "Keel" : "Crea tu contraseña"}</h1>
      <form className="form" onSubmit={submit}>
        {/* Helps the password manager save the login. */}
        <input type="text" name="username" autoComplete="username" value="keel" readOnly hidden />
        {!configured && (
          <Field label="Código de primer uso" help="Está en los registros del servidor: docker compose logs keel">
            {(a) => <input {...a} required value={code} autoComplete="one-time-code" autoCapitalize="none" spellCheck={false} onChange={(e) => setCode(e.target.value)} />}
          </Field>
        )}
        <Field label="Contraseña" help={configured ? undefined : "Mínimo 10 caracteres."}>
          {(a) => (
            <input
              {...a}
              required
              minLength={configured ? undefined : 10}
              type={visible ? "text" : "password"}
              autoComplete={configured ? "current-password" : "new-password"}
              autoCapitalize="none"
              spellCheck={false}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          )}
        </Field>
        <label className="check">
          <input type="checkbox" checked={visible} onChange={(e) => setVisible(e.target.checked)} />
          Mostrar la contraseña
        </label>
        {login.isError && (
          <p className="error" role="alert">
            {messageOf(login.error)}
          </p>
        )}
        <button className="button strong" disabled={login.isPending}>
          {login.isPending ? "Entrando…" : configured ? "Entrar" : "Crear contraseña"}
        </button>
      </form>
    </main>
  );
}
