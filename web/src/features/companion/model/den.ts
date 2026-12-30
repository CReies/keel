/** The door of whoever keeps the Banker company: where it is taken to be put away. The app has the same one, in `Den.kt`. */
export type Point = { x: number; y: number };
type Box = { left: number; top: number; right: number; bottom: number };

/** How big the door is, and from how far it opens. */
export const DOOR = 64;
export const NEAR = 64;
const APART = 12;

/** Over the icon of the Banker. If it is not in sight, in the corner, over the floor. */
export function doorAt(icon: Box | undefined, floor: { top: number; right: number }): Point {
  const isSeen = icon && icon.right > icon.left && icon.bottom > 0 && icon.top < floor.top + DOOR;
  if (!isSeen) return { x: floor.right - APART - DOOR / 2, y: floor.top - APART - DOOR / 2 };
  const half = DOOR / 2;
  // Whole, even next to an edge.
  return { x: Math.min(Math.max((icon.left + icon.right) / 2, half), floor.right - half), y: Math.max((icon.top + icon.bottom) / 2, half) };
}

export const isNear = (at: Point, door: Point) => Math.hypot(at.x - door.x, at.y - door.y) < NEAR;
