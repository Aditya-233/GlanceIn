// Google Sheets Apps Script Web App for GlanceIn
// Deploy: Extensions -> Apps Script -> paste this file -> Deploy -> New deployment -> Web app
// Execute as: Me | Who has access: Anyone
// Set Script Property "WEBHOOK_SECRET" (Project Settings -> Script Properties) if using a secret.

function doPost(e) {
  try {
    var data = JSON.parse(e.postData.contents);
    var expectedSecret = PropertiesService.getScriptProperties().getProperty("WEBHOOK_SECRET") || "";
    if (expectedSecret && data.secret !== expectedSecret) {
      return jsonResponse({ status: "ERROR", serverTimestampUtcMs: Date.now(), message: "Unauthorized" });
    }

    var ss = SpreadsheetApp.getActiveSpreadsheet();
    if (data.action === "heartbeat") {
      var hbSheet = getOrCreateSheet(ss, "Heartbeats", [
        "Server Time",
        "Device ID",
        "Pending Outbox",
        "Last Sync UTC Ms",
        "Battery %",
        "App Version",
      ]);
      var p = data.payload || {};
      hbSheet.appendRow([
        new Date(),
        p.deviceId || "",
        p.pendingOutboxCount || 0,
        p.lastSyncUtcMs || 0,
        p.batteryPct || 0,
        p.appVersion || "",
      ]);
      return jsonResponse({ status: "OK", serverTimestampUtcMs: Date.now() });
    }

    var sheet = getOrCreateSheet(ss, "Attendance", [
      "Server Time",
      "Employee Name",
      "Employee ID",
      "Punch Type",
      "Device Time",
      "Confidence",
      "Log ID",
    ]);

    // Deduplicate by Log ID (column G / index 7)
    var logId = String(data.logId || "");
    if (logId && isDuplicateLogId(sheet, logId)) {
      return jsonResponse({ status: "DUPLICATE", serverTimestampUtcMs: Date.now() });
    }

    var deviceDate = data.deviceTimestampUtcMs ? new Date(Number(data.deviceTimestampUtcMs)) : new Date();
    sheet.appendRow([
      new Date(),
      data.employeeName || "",
      data.employeeId || "",
      data.type || "",
      deviceDate,
      data.confidence || 0,
      logId,
    ]);

    return jsonResponse({ status: "OK", serverTimestampUtcMs: Date.now() });
  } catch (err) {
    return jsonResponse({ status: "ERROR", serverTimestampUtcMs: Date.now(), message: String(err) });
  }
}

function getOrCreateSheet(ss, name, headers) {
  var sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
    sheet.appendRow(headers);
    sheet.setFrozenRows(1);
  }
  return sheet;
}

function isDuplicateLogId(sheet, logId) {
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return false;
  var values = sheet.getRange(2, 7, lastRow - 1, 1).getValues();
  for (var i = 0; i < values.length; i++) {
    if (String(values[i][0]) === logId) return true;
  }
  return false;
}

function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
