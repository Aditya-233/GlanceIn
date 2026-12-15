/**
 * Google Apps Script Web App for GlanceIn Attendance Kiosk.
 * Deploy as Web App: Execute as "Me", Who has access "Anyone".
 * Set Script Property: GLANCEIN_SECRET = <your-shared-secret>
 */
function doPost(e) {
  var lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    var payload = JSON.parse(e.postData.contents);
    var expectedSecret = PropertiesService.getScriptProperties().getProperty("GLANCEIN_SECRET") || "";
    if (!expectedSecret || payload.secret !== expectedSecret) {
      return jsonOut({ status: "unauthorized", message: "Invalid secret" });
    }

    var ss = SpreadsheetApp.getActiveSpreadsheet();
    var serverNow = Date.now();

    if (payload.action === "heartbeat") {
      var statusSheet = getOrCreateSheet(ss, "Status", [
        "Device ID", "App Version", "Last Seen UTC", "Pending Queue",
        "Battery %", "Temp C", "Free MB", "Inference ms", "Degraded Reason"
      ]);
      var hb = payload.payload;
      statusSheet.getRange(2, 1, 1, 9).setValues([[
        hb.deviceId, hb.appVersion, new Date(serverNow).toISOString(),
        hb.pendingCount, hb.batteryPct, hb.tempC, hb.freeStorageMb,
        hb.lastInferenceMs, hb.degradedReason || ""
      ]]);
      return jsonOut({ status: "ok", serverTimestampUtcMs: serverNow });
    }

    var logsSheet = getOrCreateSheet(ss, "Logs", [
      "Date", "Time", "Employee ID", "Name", "Type", "Confidence", "Log ID", "Device UTC", "Server UTC"
    ]);
    var existingIds = logsSheet.getRange("G2:G").getValues().flat();
    if (existingIds.indexOf(payload.logId) !== -1) {
      return jsonOut({ status: "ok", duplicate: true, serverTimestampUtcMs: serverNow });
    }

    var dt = new Date(payload.deviceTimestampUtcMs);
    var tz = ss.getSpreadsheetTimeZone();
    logsSheet.appendRow([
      Utilities.formatDate(dt, tz, "yyyy-MM-dd"),
      Utilities.formatDate(dt, tz, "HH:mm:ss"),
      payload.employeeId,
      payload.employeeName,
      payload.type,
      payload.confidence,
      payload.logId,
      payload.deviceTimestampUtcMs,
      serverNow
    ]);

    return jsonOut({ status: "ok", serverTimestampUtcMs: serverNow });
  } finally {
    lock.releaseLock();
  }
}

function getOrCreateSheet(ss, name, headers) {
  var sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
    sheet.appendRow(headers);
  }
  return sheet;
}

function jsonOut(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
