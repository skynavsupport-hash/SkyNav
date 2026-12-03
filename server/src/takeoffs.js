// Known takeoffs: a flight that starts within 1 km of one gets its name. Anywhere else the name comes from the nearest
// village or town (OpenStreetMap). A pilot can rename the takeoff of their own flight on My flights; that changes only
// their flight, never anyone else's or the next flights.
//
// To add a takeoff: its name and the takeoff's position (decimal degrees, from a flight's first fix or a map), e.g.
//   { name: "Tower Hill, Kamshet", lat: 18.7484, lon: 73.5438 },
// then deploy. Flights already kept keep their name.
export const TAKEOFFS = [
  { name: "Tower Hill, Kamshet", lat: 18.7484, lon: 73.5438 },   // first fix of a 28 Nov 2026 flight XContest lists from "Tower Hill Kamshet"
];
