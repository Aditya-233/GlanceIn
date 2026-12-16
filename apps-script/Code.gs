/**
 * Google Apps Script Web App for GlanceIn Attendance Kiosk.
 * Deploy as Web App: Execute as "Me", Who has access "Anyone".
 */
function doPost(e) {
  var lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    var data = JSON.parse(e.postData.contents);
    var ss = SpreadsheetApp.getActiveSpreadsheet();

    if (data.action === "heartbeat") {
      var hbSheet = getOrCreateSheet(ss, "Heartbeats", [
        "Server Time",
        "Device ID",
        "Pending Outbox",
        "Last Sync UTC Ms",
        "Battery %",
        "App Version"
      ]);
      var p = data.payload || {};
      hbSheet.appendRow([
        new Date(),
        p.deviceId || "",
        p.pendingOutboxCount || 0,
        p.lastSyncUtcMs || 0,
        p.batteryPct || 0,
        p.appVersion || ""
      ]);
      return jsonResponse({ status: "OK", serverTimestampUtcMs: Date.now() });
    }

    var logId = String(data.logId || "");
    if (logId && isDuplicateLogId(logId)) {
      return jsonResponse({ status: "DUPLICATE", serverTimestampUtcMs: Date.now() });
    }

    var sheet = getOrCreateWeeklyTimesheet(ss);
    var deviceDate = data.deviceTimestampUtcMs ? new Date(Number(data.deviceTimestampUtcMs)) : new Date();
    var tz = ss.getSpreadsheetTimeZone();
    var dateStr = Utilities.formatDate(deviceDate, tz, "dd/MM/yy");
    var timeStr = Utilities.formatDate(deviceDate, tz, "HH:mm");
    var empName = String(data.employeeName || "Unknown").trim() || "Unknown";
    var punchType = String(data.type || "").toUpperCase();

    recordPunchInWeeklyTimesheet(sheet, empName, dateStr, timeStr, punchType);
    if (logId) {
      rememberLogId(logId);
    }

    return jsonResponse({ status: "OK", serverTimestampUtcMs: Date.now() });
  } catch (err) {
    return jsonResponse({ status: "ERROR", serverTimestampUtcMs: Date.now(), message: String(err) });
  } finally {
    lock.releaseLock();
  }
}

function getOrCreateWeeklyTimesheet(ss) {
  var sheet = ss.getSheetByName("Weekly_Timesheet");
  if (!sheet) {
    sheet = ss.insertSheet("Weekly_Timesheet");
    sheet.setColumnWidth(1, 220);
    sheet.setColumnWidth(2, 90);
    sheet.setColumnWidth(3, 90);
    sheet.setColumnWidth(4, 90);
    migrateFromAttendanceIfPresent(ss, sheet);
  }
  return sheet;
}

function migrateFromAttendanceIfPresent(ss, weeklySheet) {
  var oldSheet = ss.getSheetByName("Attendance");
  if (!oldSheet) return;
  var lastRow = oldSheet.getLastRow();
  if (lastRow >= 2) {
    var tz = ss.getSpreadsheetTimeZone();
    var rows = oldSheet.getRange(2, 1, lastRow - 1, 7).getValues();
    for (var i = 0; i < rows.length; i++) {
      var empName = String(rows[i][1] || "Unknown").trim() || "Unknown";
      var punchType = String(rows[i][3] || "").toUpperCase();
      var deviceVal = rows[i][4];
      var dt = deviceVal instanceof Date ? deviceVal : new Date(deviceVal);
      var logId = String(rows[i][6] || "");
      var dateStr = Utilities.formatDate(dt, tz, "dd/MM/yy");
      var timeStr = Utilities.formatDate(dt, tz, "HH:mm");
      recordPunchInWeeklyTimesheet(weeklySheet, empName, dateStr, timeStr, punchType);
      if (logId) {
        rememberLogId(logId);
      }
    }
  }
  ss.deleteSheet(oldSheet);
}

function recordPunchInWeeklyTimesheet(sheet, empName, dateStr, timeStr, punchType) {
  var block = findOrCreateEmployeeBlock(sheet, empName);
  var firstDataRow = block.headerRow + 1;
  var totalRow = block.totalRow;

  if (punchType === "OUT") {
    for (var r = totalRow - 1; r >= firstDataRow; r--) {
      var rowVals = sheet.getRange(r, 1, 1, 4).getDisplayValues()[0];
      if (rowVals[0] === dateStr && rowVals[1] !== "" && rowVals[2] === "") {
        var hours = computeDecimalHours(rowVals[1], timeStr);
        sheet.getRange(r, 3, 1, 2).setValues([[timeStr, hours]]);
        sheet.getRange(r, 4).setNumberFormat("0.00");
        updateWeeklyTotalFormula(sheet, firstDataRow, totalRow);
        return;
      }
    }
    insertDataRow(sheet, block, [dateStr, "", timeStr, ""]);
    return;
  }

  insertDataRow(sheet, block, [dateStr, timeStr, "", ""]);
}

function insertDataRow(sheet, block, values) {
  var firstDataRow = block.headerRow + 1;
  var totalRow = block.totalRow;
  var insertAt = totalRow;

  // Replace initial placeholder blank row if block has no punches yet.
  if (totalRow === firstDataRow + 1) {
    var firstVals = sheet.getRange(firstDataRow, 1, 1, 4).getDisplayValues()[0];
    if (firstVals[0] === "" && firstVals[1] === "" && firstVals[2] === "") {
      insertAt = firstDataRow;
    } else {
      sheet.insertRowBefore(totalRow);
      totalRow += 1;
    }
  } else {
    sheet.insertRowBefore(totalRow);
    totalRow += 1;
  }

  var rowRange = sheet.getRange(insertAt, 1, 1, 4);
  rowRange.setNumberFormats([["@", "@", "@", "0.00"]]);
  rowRange.setValues([values]);
  rowRange.setBackground("#FFFFFF")
    .setFontWeight("normal")
    .setFontColor("#000000")
    .setHorizontalAlignment("center")
    .setVerticalAlignment("middle")
    .setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);

  updateWeeklyTotalFormula(sheet, firstDataRow, totalRow);
}

function updateWeeklyTotalFormula(sheet, firstDataRow, totalRow) {
  var lastDataRow = totalRow - 1;
  var formula = lastDataRow >= firstDataRow ? "=SUM(D" + firstDataRow + ":D" + lastDataRow + ")" : "=0";
  sheet.getRange(totalRow, 4).setFormula(formula).setNumberFormat("0.00");
}

function findOrCreateEmployeeBlock(sheet, empName) {
  var bannerText = "Employee: " + empName;
  var lastRow = sheet.getLastRow();
  if (lastRow >= 1) {
    var colA = sheet.getRange(1, 1, lastRow, 1).getDisplayValues();
    for (var i = 0; i < colA.length; i++) {
      if (colA[i][0] === bannerText) {
        var bannerRow = i + 1;
        var headerRow = bannerRow + 1;
        var totalRow = headerRow + 1;
        while (totalRow <= lastRow && colA[totalRow - 1][0] !== "Weekly Total") {
          totalRow += 1;
        }
        return { bannerRow: bannerRow, headerRow: headerRow, totalRow: totalRow };
      }
    }
  }

  var startRow = lastRow === 0 ? 1 : lastRow + 2;
  var bannerRange = sheet.getRange(startRow, 1, 1, 4);
  bannerRange.setValues([[bannerText, "", "", ""]])
    .setBackground("#D9E2F3")
    .setFontWeight("bold")
    .setFontColor("#000000")
    .setHorizontalAlignment("center")
    .setVerticalAlignment("middle")
    .setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);

  var headerRowNew = startRow + 1;
  var headerRange = sheet.getRange(headerRowNew, 1, 1, 4);
  headerRange.setValues([["Date", "InTime", "OutTime", "Hours"]])
    .setBackground("#2F5597")
    .setFontWeight("bold")
    .setFontColor("#FFFFFF")
    .setHorizontalAlignment("center")
    .setVerticalAlignment("middle")
    .setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);

  var placeholderRow = startRow + 2;
  sheet.getRange(placeholderRow, 1, 1, 4)
    .setValues([["", "", "", ""]])
    .setHorizontalAlignment("center")
    .setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);

  var totalRowNew = startRow + 3;
  var totalRange = sheet.getRange(totalRowNew, 1, 1, 4);
  totalRange.setValues([["Weekly Total", "", "", 0]])
    .setBackground("#F2F2F2")
    .setFontWeight("bold")
    .setFontColor("#000000")
    .setHorizontalAlignment("center")
    .setVerticalAlignment("middle")
    .setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);
  sheet.getRange(totalRowNew, 4).setFormula("=SUM(D" + placeholderRow + ":D" + placeholderRow + ")")
    .setNumberFormat("0.00");

  return { bannerRow: startRow, headerRow: headerRowNew, totalRow: totalRowNew };
}

function computeDecimalHours(inTimeStr, outTimeStr) {
  var inMins = parseHHmm(inTimeStr);
  var outMins = parseHHmm(outTimeStr);
  if (inMins === null || outMins === null) return "";
  var diff = outMins - inMins;
  if (diff < 0) diff += 24 * 60;
  return Math.round((diff / 60) * 100) / 100;
}

function parseHHmm(str) {
  var parts = String(str).split(":");
  if (parts.length < 2) return null;
  var h = Number(parts[0]);
  var m = Number(parts[1]);
  if (isNaN(h) || isNaN(m)) return null;
  return h * 60 + m;
}

function isDuplicateLogId(logId) {
  var raw = PropertiesService.getScriptProperties().getProperty("PROCESSED_LOG_IDS") || "[]";
  var ids = JSON.parse(raw);
  return ids.indexOf(logId) !== -1;
}

function rememberLogId(logId) {
  var props = PropertiesService.getScriptProperties();
  var raw = props.getProperty("PROCESSED_LOG_IDS") || "[]";
  var ids = JSON.parse(raw);
  if (ids.indexOf(logId) === -1) {
    ids.push(logId);
    if (ids.length > 300) {
      ids = ids.slice(ids.length - 300);
    }
    props.setProperty("PROCESSED_LOG_IDS", JSON.stringify(ids));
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

function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
