package com.example.runtracker.core

import java.time.Instant

/** Builds a GPX 1.1 document for one run. Timestamps are UTC from the wall clock. */
fun buildGpx(name: String, points: List<RoutePoint>): String {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    sb.append("<gpx version=\"1.1\" creator=\"Run Tracker\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
    sb.append("  <trk>\n")
    sb.append("    <name>").append(xmlEscape(name)).append("</name>\n")
    sb.append("    <trkseg>\n")
    for (p in points) {
        sb.append("      <trkpt lat=\"")
            .append(String.format(java.util.Locale.US, "%.6f", p.lat))
            .append("\" lon=\"")
            .append(String.format(java.util.Locale.US, "%.6f", p.lon))
            .append("\">")
        p.altM?.takeIf { it.isFinite() }?.let {
            sb.append("<ele>").append(String.format(java.util.Locale.US, "%.1f", it)).append("</ele>")
        }
        sb.append("<time>").append(Instant.ofEpochMilli(p.wallMs).toString()).append("</time>")
        sb.append("</trkpt>\n")
    }
    sb.append("    </trkseg>\n")
    sb.append("  </trk>\n")
    sb.append("</gpx>\n")
    return sb.toString()
}

fun xmlEscape(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")
