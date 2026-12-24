import { serveCalendarImage } from "../calendar-image.js";

export async function onRequestGet({ request }) {
  return serveCalendarImage(request);
}
