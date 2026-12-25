import { serveBoxOfficeImage } from "../box-office-image.js";

export async function onRequestGet({ request, waitUntil }) {
  return serveBoxOfficeImage(request, waitUntil);
}
