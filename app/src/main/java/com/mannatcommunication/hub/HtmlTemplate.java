package com.mannatcommunication.hub;

// HTML export page (kept in code, no separate asset file)
final class HtmlTemplate {
    static final String HTML =
        "<!DOCTYPE html>\n" +
        "<html lang=\"en\">\n" +
        "<head>\n" +
        "<meta charset=\"utf-8\">\n" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n" +
        "<title>Customer List</title>\n" +
        "<style>\n" +
        ":root{--bg:#111115;--card:#1e1e24;--tx:#fff;--mu:#a0a0aa;--bd:#2c2c36;--pr:#6b5ce7;--ok:#34c37a;--no:#ff6b60}\n" +
        "*{box-sizing:border-box}\n" +
        "body{margin:0;background:var(--bg);color:var(--tx);font-family:system-ui,sans-serif}\n" +
        ".wrap{max-width:900px;margin:0 auto;padding:12px}\n" +
        ".brand{padding:6px 2px 10px}\n" +
        ".bn{color:var(--pr);font-size:22px;font-weight:700}\n" +
        ".bs{color:#b8b8c0;font-size:13px;margin-top:2px}\n" +
        ".bar{position:sticky;top:0;background:var(--bg);padding:8px 0;z-index:5}\n" +
        "input{width:100%;padding:12px;font-size:16px;border:1px solid #3a3a46;border-radius:14px;background:var(--card);color:var(--tx)}\n" +
        ".row{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px;align-items:center;justify-content:center}\n" +
        "button{font:inherit;font-size:14px;color:#fff;padding:11px 16px;border-radius:14px;cursor:pointer;border:1px solid rgba(255,255,255,.35);background:linear-gradient(180deg,rgba(255,255,255,.26),rgba(255,255,255,.07))}\n" +
        "#cnt{color:var(--mu);font-size:13px;margin:6px 2px}\n" +
        ".item{display:flex;gap:10px;align-items:center;background:var(--card);border:1px solid var(--bd);border-radius:16px;padding:12px;margin-top:8px;cursor:pointer;user-select:none;-webkit-user-select:none;-webkit-touch-callout:none}\n" +
        ".info{flex:1;min-width:0}\n" +
        ".nm{font-weight:600;font-size:16px}\n" +
        ".sub{color:var(--mu);font-size:13px;margin-top:2px;word-break:break-all}\n" +
        ".dv b{display:inline-block;min-width:34px}\n" +
        ".tag{display:inline-block;font-size:12px;padding:1px 7px;border-radius:99px;border:1px solid currentColor;margin-left:6px}\n" +
        ".call{background:linear-gradient(180deg,#34d27b,#128a47);color:#fff;padding:13px 18px;font-weight:600;border-radius:16px;text-decoration:none;white-space:nowrap;border:1px solid rgba(255,255,255,.3)}\n" +
        ".empty{text-align:center;color:var(--mu);padding:30px}\n" +
        "\n" +
        "/* ---------- आधुनिक एडिट शीट ---------- */\n" +
        ".modal{display:none;position:fixed;inset:0;background:rgba(5,5,10,.72);-webkit-backdrop-filter:blur(6px);backdrop-filter:blur(6px);align-items:flex-end;justify-content:center;z-index:20}\n" +
        ".sheet{width:100%;max-width:520px;max-height:94vh;overflow:auto;background:linear-gradient(180deg,#272731,#18181e);border:1px solid rgba(255,255,255,.08);border-bottom:0;border-radius:26px 26px 0 0;padding:10px 18px 30px;box-shadow:0 -14px 44px rgba(0,0,0,.55);animation:up .22s ease-out}\n" +
        "@keyframes up{from{transform:translateY(40px);opacity:0}to{transform:none;opacity:1}}\n" +
        "@media(min-width:600px){.modal{align-items:center}.sheet{border-radius:26px;border-bottom:1px solid rgba(255,255,255,.08);max-height:90vh}}\n" +
        ".grab{width:42px;height:4px;border-radius:4px;background:#4a4a58;margin:2px auto 8px}\n" +
        ".back{width:40px;height:40px;padding:0;border-radius:50%;font-size:20px;line-height:1}\n" +
        ".fld{margin-top:14px}\n" +
        ".fld label{display:block;font-size:11px;letter-spacing:.9px;text-transform:uppercase;color:var(--mu);margin:0 0 6px 4px;font-weight:600}\n" +
        ".fld input{background:#14141a;border:1px solid #33333f;border-radius:14px;padding:13px 14px;transition:border-color .15s,box-shadow .15s}\n" +
        ".fld input:focus{outline:none;border-color:var(--pr);box-shadow:0 0 0 3px rgba(107,92,231,.28)}\n" +
        ".two{display:grid;grid-template-columns:1fr 1fr;gap:10px}\n" +
        ".k-idu input{border-left:3px solid #4da3ff}\n" +
        ".k-stb input{border-left:3px solid #b18cff}\n" +
        ".k-odu input{border-left:3px solid #2ed3b7}\n" +
        ".flash input{border-color:var(--ok);box-shadow:0 0 0 3px rgba(52,195,122,.4)}\n" +
        ".hint{font-size:12px;color:var(--mu);margin:16px 4px 0}\n" +
        ".chips{display:flex;flex-wrap:wrap;gap:8px}\n" +
        ".chip{padding:10px 15px;border-radius:99px;font-size:14px;border:1px solid #3a3a46;background:#14141a;color:#d8d8e0}\n" +
        ".chip.on{background:var(--cc);border-color:var(--cc);color:#101014;font-weight:700}\n" +
        "</style>\n" +
        "</head>\n" +
        "<body>\n" +
        "<div class=\"wrap\">\n" +
        "<div class=\"brand\"><div class=\"bn\">Mannat Communication</div><div class=\"bs\">Jio AirFiber Customer Records</div><div class=\"bs\">Tarsem ji - M: 9988863580</div></div>\n" +
        "<div class=\"bar\">\n" +
        "  <input id=\"q\" type=\"search\" placeholder=\"🔍\" autocomplete=\"off\">\n" +
        "  <div class=\"row\">\n" +
        "    <button id=\"nw\">➕ New Customer</button>\n" +
        "    <button id=\"dl\">💾 Save HTML</button>\n" +
        "  </div>\n" +
        "</div>\n" +
        "<div id=\"cnt\"></div>\n" +
        "<div id=\"list\"></div>\n" +
        "</div>\n" +
        "\n" +
        "<div id=\"m\" class=\"modal\"><div class=\"sheet\" id=\"sh\">\n" +
        "  <div class=\"grab\"></div>\n" +
        "  <button class=\"back\" id=\"bk\" aria-label=\"Back\">←</button>\n" +
        "  <div id=\"fs\"></div>\n" +
        "</div></div>\n" +
        "\n" +
        "<script>\n" +
        "const SEED=__DATA__;/*END*/\n" +
        "const KEY=\"cl___STAMP__\";\n" +
        "let D=SEED, cur=-1, curSt=\"\", isOpen=false, lp=null, lpHit=false;\n" +
        "try{const s=localStorage.getItem(KEY);if(s)D=JSON.parse(s)}catch(e){}\n" +
        "const $=id=>document.getElementById(id);\n" +
        "const PRE=[\"Done\",\"Yes\",\"Call Not Picked\",\"Not Returning\"];\n" +
        "const esc=s=>String(s==null?\"\":s).replace(/&/g,\"&amp;\").replace(/</g,\"&lt;\").replace(/>/g,\"&gt;\").replace(/\"/g,\"&quot;\");\n" +
        "function col(o){\n" +
        "  const l=(o.status||\"\").toLowerCase().trim();\n" +
        "  if(!l)return \"\";\n" +
        "  if(l.includes(\"not pick\"))return \"#ffd600\";                       // yellow\n" +
        "  if(l.startsWith(\"done\"))return \"#2ecc71\";                         // green\n" +
        "  if(l===\"yes\"||l===\"y\"||l===\"ok\")return \"#ff9800\";                 // orange\n" +
        "  if(l.startsWith(\"not\")||l===\"no\"||l.includes(\"switch\"))return \"#ff4d4d\"; // red\n" +
        "  return \"\";\n" +
        "}\n" +
        "function save(){try{localStorage.setItem(KEY,JSON.stringify(D))}catch(e){}}\n" +
        "\n" +
        "/* ---------- RSN पहचान: 15 अक्षर, R से शुरू; 4-5 अक्षर = HG (IDU) / SB (STB) / OD (ODU और C6) ---------- */\n" +
        "const RE=/(?<![A-Z0-9])R[A-Z0-9]{14}(?![A-Z0-9])/g;\n" +
        "const KIND={HG:\"idu\",SB:\"stb\",OD:\"odu\"};\n" +
        "const kindOf=r=>KIND[r.slice(3,5)]||\"\";\n" +
        "function devs(o){\n" +
        "  const d={idu:\"\",stb:\"\",odu:\"\"};\n" +
        "  if(o.idu!==undefined||o.odu!==undefined){d.idu=o.idu||\"\";d.stb=o.stb||\"\";d.odu=o.odu||\"\";return d}\n" +
        "  const t=String(o.type||\"\").toUpperCase();\n" +
        "  const fb0=(t.includes(\"ODU\")||t.includes(\"C6\"))?\"odu\":t.includes(\"STB\")?\"stb\":\"idu\";\n" +
        "  [[o.rsn,fb0],[o.stb,\"stb\"]].forEach(([v,fb])=>{\n" +
        "    const s=String(v==null?\"\":v).trim();if(!s)return;\n" +
        "    const m=s.toUpperCase().match(RE);\n" +
        "    if(m)m.forEach(r=>{const k=kindOf(r)||fb;if(!d[k].split(\" \").includes(r))d[k]=(d[k]+\" \"+r).trim()});\n" +
        "    else if(!d[fb])d[fb]=s;\n" +
        "  });\n" +
        "  return d;\n" +
        "}\n" +
        "function sortedDevices(){\n" +
        "  const out={idu:[],stb:[],odu:[]},moved=[];\n" +
        "  [\"idu\",\"stb\",\"odu\"].forEach(k=>{\n" +
        "    const el=$(\"f_\"+k);if(!el)return;\n" +
        "    const rest=el.value.toUpperCase().replace(RE,r=>{\n" +
        "      const kk=kindOf(r)||k;\n" +
        "      if(kk!==k)moved.push(kk);\n" +
        "      if(!out[kk].includes(r))out[kk].push(r);\n" +
        "      return \" \";\n" +
        "    });\n" +
        "    const x=rest.replace(/\\b(C6|ODU|IDU|STB)\\b[-:]?/g,\"\").replace(/[\\s,;:-]+/g,\" \").trim();\n" +
        "    if(x)out[k].push(x);\n" +
        "  });\n" +
        "  return {out,moved};\n" +
        "}\n" +
        "function autoSort(){\n" +
        "  const {out,moved}=sortedDevices();\n" +
        "  if(!moved.length)return;\n" +
        "  [\"idu\",\"stb\",\"odu\"].forEach(k=>{$(\"f_\"+k).value=out[k].join(\" \")});\n" +
        "  [...new Set(moved)].forEach(k=>{\n" +
        "    const w=$(\"f_\"+k).parentNode;\n" +
        "    w.classList.add(\"flash\");setTimeout(()=>w.classList.remove(\"flash\"),900);\n" +
        "  });\n" +
        "}\n" +
        "\n" +
        "/* ---------- लिस्ट ---------- */\n" +
        "function render(){\n" +
        "  const words=$(\"q\").value.trim().toLowerCase().split(/\\s+/).filter(Boolean), rows=[];\n" +
        "  D.forEach((o,i)=>{\n" +
        "    const hay=Object.values(o).join(\" \").toLowerCase();\n" +
        "    if(words.every(w=>hay.includes(w)))rows.push([o,i]);\n" +
        "  });\n" +
        "  $(\"cnt\").textContent=rows.length+\" / \"+D.length;\n" +
        "  $(\"list\").innerHTML=rows.length?rows.map(([o,i])=>{\n" +
        "    const n=String(o.mobile||\"\").replace(/\\D/g,\"\").slice(-10);\n" +
        "    const c=col(o), st=c?` style=\"color:${c}\"`:\"\";\n" +
        "    const d=devs(o);\n" +
        "    const dv=(l,v,cl)=>v?`<div class=\"sub dv\"${st}><b style=\"color:${cl}\">${l}</b> ${esc(v)}</div>`:\"\";\n" +
        "    return `<div class=\"item\" data-i=\"${i}\"><div class=\"info\">\n" +
        "      <div class=\"nm\"${st}>${esc(o.name)}${o.status?`<span class=\"tag\">${esc(o.status)}</span>`:\"\"}</div>\n" +
        "      ${o.id?`<div class=\"sub\"${st}>WO: ${esc(o.id)}</div>`:\"\"}\n" +
        "      ${o.father?`<div class=\"sub\"${st}>👤 Father: ${esc(o.father)}</div>`:\"\"}\n" +
        "      <div class=\"sub\"${st}>📍 ${esc(o.village)} · 📱 ${esc(o.mobile)}</div>\n" +
        "      ${o.near?`<div class=\"sub\"${st}>🏠 Near by: ${esc(o.near)}</div>`:\"\"}\n" +
        "      ${dv(\"IDU\",d.idu,\"#4da3ff\")}${dv(\"STB\",d.stb,\"#b18cff\")}${dv(\"ODU\",d.odu,\"#2ed3b7\")}</div>\n" +
        "      ${n.length===10?`<a class=\"call\" href=\"tel:+91${n}\">📞 Call</a>`:\"\"}</div>`;\n" +
        "  }).join(\"\"):'<div class=\"empty\">—</div>';\n" +
        "}\n" +
        "\n" +
        "/* ---------- एडिट शीट ---------- */\n" +
        "function fld(k,l,v,x,c){\n" +
        "  return `<div class=\"fld ${c||\"\"}\"><label>${l}</label><input data-k=\"${k}\" id=\"f_${k}\" value=\"${esc(v)}\" autocomplete=\"off\" ${x||\"\"}></div>`;\n" +
        "}\n" +
        "function chipsHtml(){\n" +
        "  const list=PRE.slice();\n" +
        "  if(curSt&&!list.some(x=>x.toLowerCase()===curSt.toLowerCase()))list.push(curSt);\n" +
        "  return list.map(s=>{\n" +
        "    const c=col({status:s})||\"#8a8a99\";\n" +
        "    const on=s.toLowerCase()===curSt.toLowerCase();\n" +
        "    return `<button type=\"button\" class=\"chip${on?\" on\":\"\"}\" data-s=\"${esc(s)}\" style=\"--cc:${c}\">${esc(s)}</button>`;\n" +
        "  }).join(\"\");\n" +
        "}\n" +
        "function openM(i){\n" +
        "  cur=i;const o=i>=0?D[i]:{};const d=devs(o);\n" +
        "  curSt=o.status||\"\";\n" +
        "  $(\"fs\").innerHTML=\n" +
        "    fld(\"id\",\"Work Order No.\",o.id)+\n" +
        "    fld(\"name\",\"Customer Name\",o.name)+\n" +
        "    fld(\"father\",\"Father Name\",o.father)+\n" +
        "    `<div class=\"two\">${fld(\"village\",\"Village / Location\",o.village)}${fld(\"near\",\"Near By\",o.near)}</div>`+\n" +
        "    fld(\"mobile\",\"Mobile Number\",o.mobile,'inputmode=\"tel\"')+\n" +
        "    `<div class=\"hint\">IDU / STB / ODU: paste any number in any box, it sorts itself</div>`+\n" +
        "    fld(\"idu\",\"IDU\",d.idu,\"\",\"k-idu\")+\n" +
        "    fld(\"stb\",\"STB\",d.stb,\"\",\"k-stb\")+\n" +
        "    `<div class=\"fld\"><label>Status</label><div class=\"chips\" id=\"chips\">${chipsHtml()}</div></div>`+\n" +
        "    fld(\"odu\",\"ODU\",d.odu,\"\",\"k-odu\");\n" +
        "  $(\"m\").style.display=\"flex\";\n" +
        "  $(\"sh\").scrollTop=0;\n" +
        "  isOpen=true;\n" +
        "  history.pushState({m:1},\"\");\n" +
        "  if(i<0)setTimeout(()=>{const f=$(\"f_id\");if(f)f.focus()},60);\n" +
        "}\n" +
        "function commit(){\n" +
        "  if(!isOpen)return;\n" +
        "  const o={};\n" +
        "  document.querySelectorAll(\"#fs [data-k]\").forEach(x=>o[x.dataset.k]=x.value.trim());\n" +
        "  const s=sortedDevices().out;\n" +
        "  o.idu=s.idu.join(\" \");o.stb=s.stb.join(\" \");o.odu=s.odu.join(\" \");\n" +
        "  o.status=curSt;\n" +
        "  o.type=o.odu?\"ODU\":o.idu?\"IDU\":o.stb?\"STB\":\"\";   // पुराने फ़ॉर्मेट से मेल के लिए\n" +
        "  o.rsn=o.odu||o.idu||o.stb;\n" +
        "  const any=Object.keys(o).some(k=>k!==\"type\"&&k!==\"rsn\"&&o[k]);\n" +
        "  if(cur>=0)D[cur]=Object.assign(D[cur],o);\n" +
        "  else if(any)D.unshift(o);\n" +
        "  isOpen=false;\n" +
        "  if(any||cur>=0)save();\n" +
        "  $(\"m\").style.display=\"none\";\n" +
        "  render();\n" +
        "}\n" +
        "function goBack(){if(isOpen)history.back()}\n" +
        "window.addEventListener(\"popstate\",commit);\n" +
        "document.addEventListener(\"keydown\",e=>{if(e.key===\"Escape\")goBack()});\n" +
        "$(\"bk\").onclick=goBack;\n" +
        "$(\"m\").onclick=e=>{if(e.target===$(\"m\"))goBack()};\n" +
        "$(\"fs\").addEventListener(\"input\",e=>{const k=e.target.dataset&&e.target.dataset.k;if(k===\"idu\"||k===\"stb\"||k===\"odu\")autoSort()});\n" +
        "$(\"fs\").addEventListener(\"click\",e=>{\n" +
        "  const b=e.target.closest(\".chip\");if(!b)return;\n" +
        "  const s=b.dataset.s;\n" +
        "  curSt=(curSt.toLowerCase()===s.toLowerCase())?\"\":s;\n" +
        "  $(\"chips\").innerHTML=chipsHtml();\n" +
        "});\n" +
        "\n" +
        "/* ---------- लिस्ट पर क्लिक / लंबा दबाना (डिलीट) ---------- */\n" +
        "$(\"q\").oninput=render;\n" +
        "$(\"list\").onclick=e=>{\n" +
        "  if(lpHit){lpHit=false;return}\n" +
        "  if(e.target.closest(\"a\"))return;\n" +
        "  const it=e.target.closest(\".item\");if(it)openM(+it.dataset.i);\n" +
        "};\n" +
        "$(\"list\").addEventListener(\"contextmenu\",e=>e.preventDefault());\n" +
        "$(\"list\").addEventListener(\"pointerdown\",e=>{\n" +
        "  const it=e.target.closest(\".item\");if(!it||e.target.closest(\"a\"))return;\n" +
        "  lpHit=false;clearTimeout(lp);\n" +
        "  lp=setTimeout(()=>{\n" +
        "    lpHit=true;\n" +
        "    const i=+it.dataset.i;\n" +
        "    if(confirm(\"Delete \\\"\"+(D[i].name||\"this customer\")+\"\\\"?\")){D.splice(i,1);save();render();}\n" +
        "  },700);\n" +
        "});\n" +
        "[\"pointerup\",\"pointercancel\",\"pointerleave\"].forEach(ev=>$(\"list\").addEventListener(ev,()=>clearTimeout(lp)));\n" +
        "$(\"nw\").onclick=()=>openM(-1);\n" +
        "$(\"dl\").onclick=()=>{\n" +
        "  const json=JSON.stringify(D).replace(/</g,\"\\\\u003c\");\n" +
        "  let h=\"<!DOCTYPE html>\\n\"+document.documentElement.outerHTML;\n" +
        "  h=h.replace(/const SEED=[\\s\\S]*?;\\/\\*END\\*\\//,()=>\"const SEED=\"+json+\";/*END*/\");\n" +
        "  h=h.replace(/const KEY=\"[^\"]*\";/,()=>'const KEY=\"cl_'+Date.now()+'\";');\n" +
        "  const a=document.createElement(\"a\");\n" +
        "  a.href=URL.createObjectURL(new Blob([h],{type:\"text/html\"}));\n" +
        "  a.download=\"customer_list.html\";a.click();\n" +
        "};\n" +
        "render();\n" +
        "</script>\n" +
        "</body>\n" +
        "</html>\n";
}
