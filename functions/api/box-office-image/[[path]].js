import { serveBoxOfficeImage } from "../box-office-image.js";

export async function onRequestGet({ request }) {
  return serveBoxOfficeImage(request);
}
