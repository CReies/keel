import { useState } from "react";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { choose } from "../facades/company.ts";
import { useOwnFriends } from "../facades/friends.ts";
import { FRIENDS } from "../model/friends.ts";
import { CompanyForm } from "./CompanyForm.tsx";
import "./companion.css";
import { tr } from "../../../shared/language/tr.ts";

/** Asked once, on entering the Banker. Closing it is also an answer: later it is in the settings. */
export default function FirstTime() {
  const [open, setOpen] = useState(true);
  const own = useOwnFriends();
  function answer(...what: Parameters<typeof choose>) {
    setOpen(false);
    choose(...what);
  }
  return (
    <Sheet title={tr("¿Quién te acompaña?")} open={open} onClose={() => answer("", undefined)}>
      <CompanyForm company={{ asked: false }} friends={[...FRIENDS, ...own]} onSave={answer}>
        <button type="button" className="button quiet" onClick={() => answer("", undefined)}>
          {tr("Ahora no")}
        </button>
      </CompanyForm>
    </Sheet>
  );
}
