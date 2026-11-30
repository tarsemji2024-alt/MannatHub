package com.mannatcommunication.hub

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream

/** Writes one self-contained HTML page (IDU / STB / ODU tabs + search) that opens in any browser. */
object HtmlExporter {

    fun write(out: OutputStream, sheets: List<Pair<String, List<String>>>, date: String) {
        val data = JSONObject()
        for ((name, items) in sheets) {
            val arr = JSONArray()
            items.forEachIndexed { i, rsn ->
                if (rsn.isNotEmpty()) arr.put(JSONArray().put(i + 1).put(rsn))
            }
            data.put(name, arr)
        }
        val html = TEMPLATE
            .replace("%%DATA%%", data.toString())
            .replace("%%DATE%%", date)
        out.write(html.toByteArray(Charsets.UTF_8))
    }

    private val TEMPLATE = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>HSP RSN %%DATE%%</title>
<style>
*{box-sizing:border-box}
body{margin:0;background:#0f0f14;color:#fff;font-family:Arial,Helvetica,sans-serif}
.wrap{max-width:720px;margin:0 auto;padding:16px}
.head{background:linear-gradient(135deg,#6c5df5,#3b2fb5);border-radius:20px;padding:20px;text-align:center}
.head h1{margin:0;font-size:24px}
.head p{margin:6px 0 0;color:#d9d6ff;font-size:14px}
.search{width:100%;margin:16px 0 10px;padding:14px 16px;border-radius:14px;border:1px solid #34344a;background:#1c1c26;color:#fff;font-size:16px;outline:none}
.tabs{display:flex;gap:8px;margin-bottom:10px}
.tab{flex:1;text-align:center;padding:12px 6px;border-radius:14px;background:#1c1c26;border:1px solid #34344a;color:#a6a6b8;font-weight:bold;cursor:pointer}
.tab.on{background:#6c5df5;border-color:#6c5df5;color:#fff}
.info{color:#a6a6b8;font-size:14px;margin:8px 2px}
.row{display:flex;align-items:center;background:#1c1c26;border:1px solid #2a2a3a;border-radius:14px;padding:13px 14px;margin-bottom:8px}
.n{width:56px;color:#8f86ff;font-weight:bold}
.r{flex:1;font-size:16px;letter-spacing:.5px;word-break:break-all}
mark{background:#fde047;color:#000;border-radius:3px;padding:0 2px}
</style>
</head>
<body>
<div class="wrap">
<div class="head"><h1>HSP RSN</h1><p>%%DATE%%</p></div>
<input class="search" id="q" placeholder="Search RSN..." autocomplete="off">
<div class="tabs" id="tabs"></div>
<div class="info" id="info"></div>
<div id="list"></div>
</div>
<script>
var DATA = %%DATA%%;
var TYPES = ["IDU","STB","ODU"];
var cur = "IDU";
function hit(s, q){ return q === "" || s.toUpperCase().indexOf(q) >= 0; }
function render(){
  var q = document.getElementById("q").value.trim().toUpperCase();
  var tabs = document.getElementById("tabs");
  tabs.innerHTML = "";
  TYPES.forEach(function(t){
    var items = DATA[t] || [];
    var n = 0;
    items.forEach(function(x){ if (hit(x[1], q)) n++; });
    var d = document.createElement("div");
    d.className = "tab" + (t === cur ? " on" : "");
    d.textContent = t + " (" + n + ")";
    d.onclick = function(){ cur = t; render(); };
    tabs.appendChild(d);
  });
  var list = document.getElementById("list");
  list.innerHTML = "";
  var shown = 0;
  (DATA[cur] || []).forEach(function(x){
    if (!hit(x[1], q)) return;
    shown++;
    var row = document.createElement("div");
    row.className = "row";
    var a = document.createElement("div");
    a.className = "n";
    a.textContent = x[0];
    var b = document.createElement("div");
    b.className = "r";
    var s = x[1];
    var p = q === "" ? -1 : s.toUpperCase().indexOf(q);
    if (p >= 0){
      b.appendChild(document.createTextNode(s.substring(0, p)));
      var m = document.createElement("mark");
      m.textContent = s.substring(p, p + q.length);
      b.appendChild(m);
      b.appendChild(document.createTextNode(s.substring(p + q.length)));
    } else {
      b.textContent = s;
    }
    row.appendChild(a);
    row.appendChild(b);
    list.appendChild(row);
  });
  document.getElementById("info").textContent = q === ""
    ? "Total " + (DATA[cur] || []).length + " devices in " + cur
    : shown + " results in " + cur;
}
document.getElementById("q").oninput = render;
render();
</script>
</body>
</html>
"""
}
