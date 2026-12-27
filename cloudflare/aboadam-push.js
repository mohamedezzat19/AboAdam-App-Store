const OWNER = "mohamedezzat19";
const APPS = [
  {id:"share",name:"AboAdam Share",packageName:"com.aboezzat.share",repo:"AboAdam-share"},
  {id:"cast",name:"AboAdam Cast",packageName:"com.aboezzat.share.legacy",repo:"AboEzzat-Cast"},
  {id:"receiver",name:"AboAdam Receiver",packageName:"com.aboezzat.receiver",repo:"AboEzzat-Receiver"},
  {id:"vpn",name:"AboAdam VPN",packageName:"com.aboezzat.proxy",repo:"AboEzzat-VPN"},
  {id:"router",name:"AboAdam Router",packageName:"com.aboadam.router",repo:"AboAdam-Router"},
  {id:"player",name:"AboAdam Player",packageName:"com.aboezzat.videoplayer",repo:"AboEzzat-Player"},
  {id:"proxy-router",name:"AboAdam Proxy Router",packageName:"com.aboezzat.proxyrouter",repo:"AboEzzat-Proxy-Router"},
  {id:"multi-audio",name:"AboAdam Multi Audio",packageName:"com.aboezzat.multiaudio",repo:"AboEzzat-Multi-Audio"},
  {id:"autotap",name:"AboAdam AutoTap",packageName:"com.aboezzat.autotap",repo:"AboAdam-AutoTap"},
  {id:"downloader",name:"AboAdam Downloader",packageName:"com.aboadam.downloader",repo:"AboAdam_Downloader"},
  {id:"app-store",name:"AboAdam App Store",packageName:"com.aboadam.appstore",repo:"AboAdam-App-Store"}
];
let cachedToken = null;
const json = (value, status=200) => new Response(JSON.stringify(value), {status,headers:{"content-type":"application/json; charset=utf-8","cache-control":"no-store"}});
function b64url(bytes) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g,"").replace(/\+/g,"-").replace(/\//g,"_");
}
function privateKeyBytes(pem) {
  const raw = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g,"");
  return Uint8Array.from(atob(raw), c => c.charCodeAt(0));
}
async function accessToken(account) {
  const now = Math.floor(Date.now()/1000);
  if (cachedToken && cachedToken.expiry > now+60) return cachedToken.value;
  const header = b64url(new TextEncoder().encode(JSON.stringify({alg:"RS256",typ:"JWT"})));
  const claims = b64url(new TextEncoder().encode(JSON.stringify({
    iss:account.client_email,
    scope:"https://www.googleapis.com/auth/firebase.messaging",
    aud:"https://oauth2.googleapis.com/token",
    iat:now, exp:now+3600
  })));
  const unsigned = header+"."+claims;
  const key = await crypto.subtle.importKey("pkcs8",privateKeyBytes(account.private_key),
    {name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["sign"]);
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5",key,new TextEncoder().encode(unsigned));
  const assertion = unsigned+"."+b64url(new Uint8Array(signature));
  const response = await fetch("https://oauth2.googleapis.com/token",{
    method:"POST",
    headers:{"content-type":"application/x-www-form-urlencoded"},
    body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion})
  });
  if (!response.ok) throw new Error("Google OAuth failed: "+response.status);
  const data = await response.json();
  cachedToken = {value:data.access_token,expiry:now+(data.expires_in||3600)};
  return cachedToken.value;
}
async function notify(env, app, release, account) {
  const token = await accessToken(account);
  const versionCode = await extractVersionCode(release);
  const message = {
    message:{
      topic:"aboadam-store-updates",
      android:{priority:"HIGH"},
      data:{
        app_id:app.id,app_name:app.name,package_name:app.packageName,
        version:release.name||release.tag_name||"إصدار جديد",
        version_code:versionCode,
        published_at:release.published_at||"",
        apk_size:String((release.assets||[]).find(a=>String(a.name||"").toLowerCase().endsWith(".apk"))?.size||0),
        tag:release.tag_name||"",release_url:release.html_url||"",repository:app.repo
      }
    }
  };
  const response = await fetch("https://fcm.googleapis.com/v1/projects/"+account.project_id+"/messages:send",{
    method:"POST",headers:{authorization:"Bearer "+token,"content-type":"application/json"},
    body:JSON.stringify(message)
  });
  if (!response.ok) throw new Error("FCM send failed: "+response.status+" "+(await response.text()).slice(0,250));
  return response.json();
}
function isDevelopmentRelease(release) {
  const identity = ((release.tag_name||"")+" "+(release.name||"")).toLowerCase();
  if (/(^|[^a-z])(debug|dev|development|test)([^a-z]|$)/.test(identity)) return true;
  const assets = Array.isArray(release.assets) ? release.assets : [];
  return assets.length>0 && assets.every(a => /debug|dev-build|test-build/i.test(String(a.name||"")));
}
async function extractVersionCode(release) {
  const text = String(release.body||"");
  const match = text.match(/version\s*[_ ]?code\s*[:=]\s*(\d+)/i);
  if (match) return match[1];
  const asset = (release.assets||[]).find(a => /update\.json$/i.test(String(a.name||"")));
  if (!asset || !asset.browser_download_url) return "";
  try {
    const response = await fetch(asset.browser_download_url,{headers:{"user-agent":"AboAdam-Push-Worker"}});
    if (!response.ok) return "";
    const manifest = await response.json();
    return manifest.versionCode==null ? "" : String(manifest.versionCode);
  } catch (_) { return ""; }
}
async function fetchRelease(env, repo, id) {
  const response = await fetch("https://api.github.com/repos/"+OWNER+"/"+repo+"/releases/"+id,{
    headers:{accept:"application/vnd.github+json",authorization:"Bearer "+env.GH_TOKEN,
      "x-github-api-version":"2022-11-28","user-agent":"AboAdam-Push-Worker"}
  });
  return response.ok ? response.json() : null;
}
async function scan(env) {
  if (!env.GH_TOKEN || !env.FIREBASE_SERVICE_ACCOUNT_JSON || !env.PUSH_STATE) throw new Error("Missing Worker secrets or PUSH_STATE KV binding");
  const account = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON);
  for (const app of APPS) {
    const key = "release:"+app.repo;
    try {
      const response = await fetch("https://api.github.com/repos/"+OWNER+"/"+app.repo+"/releases?per_page=100",{
        headers:{accept:"application/vnd.github+json",authorization:"Bearer "+env.GH_TOKEN,
          "x-github-api-version":"2022-11-28","user-agent":"AboAdam-Push-Worker"}
      });
      if (response.status===404) continue;
      if (!response.ok) throw new Error("GitHub returned "+response.status);
      const releases = await response.json();
      const release = releases.find(r => !r.draft && !r.prerelease && !isDevelopmentRelease(r)
        && Array.isArray(r.assets) && r.assets.some(a => String(a.name||"").toLowerCase().endsWith(".apk")
          && !/debug|dev-build|test-build/i.test(String(a.name||""))));
      if (!release) continue;
      const previous = await env.PUSH_STATE.get(key);
      if (previous===null) { await env.PUSH_STATE.put(key,String(release.id)); continue; }
      if (previous===String(release.id)) continue;
      const previousRelease = await fetchRelease(env,app.repo,previous);
      if (previousRelease && isDevelopmentRelease(previousRelease)) {
        await env.PUSH_STATE.put(key,String(release.id));
        continue;
      }
      await notify(env,app,release,account);
      await env.PUSH_STATE.put(key,String(release.id));
    } catch (error) {
      console.error("AboAdam push scan "+app.repo+": "+String(error));
    }
  }
}
export default {
  async fetch(request,env) {
    const url = new URL(request.url);
    if (request.method==="GET" && url.pathname==="/health") return json({status:"ok",service:"AboAdam release push"});
    if (request.method==="POST" && url.pathname==="/scan") {
      if (!env.SCAN_SECRET || request.headers.get("authorization")!=="Bearer "+env.SCAN_SECRET) return json({error:"unauthorized"},401);
      try { await scan(env); return json({status:"scan_complete"}); }
      catch (error) { return json({error:String(error.message||error)},503); }
    }
    return json({error:"not_found"},404);
  },
  async scheduled(event,env,ctx) { ctx.waitUntil(scan(env)); }
};
