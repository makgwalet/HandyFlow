// The sender's colour and logo on the public signing page. Both come from the server, but this page is open to anyone with a link,
// so each is checked again here before it reaches a style or an image.

/** A #rrggbb colour, or null. */
export function safeAccent(c: string | null | undefined): string | null {
  return c && /^#[0-9a-fA-F]{6}$/.test(c) ? c : null
}

/** An inline image only (data:image/png, jpeg, gif, webp). Never a link, never svg (it can carry script). */
export function isDataImage(src: string | null | undefined): boolean {
  return !!src && /^data:image\/(png|jpe?g|gif|webp);base64,[A-Za-z0-9+/=]+$/.test(src)
}
