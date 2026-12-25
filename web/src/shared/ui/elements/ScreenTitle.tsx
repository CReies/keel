/** The heading of a page that still does not show its own: it is only for the screen readers. */
export const ScreenTitle = ({ children }: { children: string | undefined }) => (children ? <h1 className="sr-only">{children}</h1> : null);
