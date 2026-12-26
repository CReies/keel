import type { ComponentProps } from "react";
import { navigate } from "../../lib/route.ts";

export function Link({ href, stay = false, onClick, children, ...rest }: ComponentProps<"a"> & { href: string; stay?: boolean }) {
  return (
    <a
      href={href}
      {...rest}
      onClick={(e) => {
        onClick?.(e);
        if (e.defaultPrevented || e.button || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey) return;
        e.preventDefault();
        navigate(href, { stay });
      }}
    >
      {children}
    </a>
  );
}
