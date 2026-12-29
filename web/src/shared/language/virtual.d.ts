declare module "virtual:language/*" {
  const catalog: { texts: Record<string, string>; plurals: Record<string, Partial<Record<Intl.LDMLPluralRule, string>>> };
  export default catalog;
}
