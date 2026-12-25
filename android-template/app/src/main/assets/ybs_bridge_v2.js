(function () {
  if (window.__ybsBridgeV2Ready) return;
  window.__ybsBridgeV2Ready = true;

  var root = window.android = window.android || {};
  var pending = {};
  var seq = 0;

  function nextKey(prefix) {
    seq += 1;
    return "__ybs_cb_" + prefix + "_" + seq;
  }

  function wrapNativePromise(moduleObj, fnName, prefix, argList) {
    return new Promise(function (resolve, reject) {
      if (!moduleObj || typeof moduleObj[fnName] !== "function") {
        reject(new Error("Module/method android." + prefix + "." + fnName + " tidak aktif"));
        return;
      }
      var cbName = nextKey(prefix);
      window[cbName] = function (raw) {
        delete window[cbName];
        try {
          var parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
          if (parsed && parsed.error) {
            reject(new Error(parsed.error));
          } else {
            resolve(parsed);
          }
        } catch (err) {
          resolve(raw);
        }
      };
      try {
        moduleObj[fnName].apply(moduleObj, argList.concat(["window." + cbName]));
      } catch (err) {
        delete window[cbName];
        reject(err);
      }
    });
  }

  // Expose legacy android.<module> objects mapped to native @JavascriptInterface handles
  if (window._ybs_network) root.network = window._ybs_network;
  if (window._ybs_audio) root.audio = window._ybs_audio;
  if (window._ybs_sensor) root.sensor = window._ybs_sensor;
  if (window._ybs_feature) root.feature = window._ybs_feature;
  if (window._ybs_camera) root.camera = window._ybs_camera;
  if (window._ybs_ui) root.ui = window._ybs_ui;
  if (window._ybs_auth) root.auth = window._ybs_auth;
  if (window._ybs_printer) root.printer = { escpos: window._ybs_printer };

  var netListeners = [];
  window.__ybsNetworkEvent = function (raw) {
    var payload = raw;
    try { if (typeof raw === "string") payload = JSON.parse(raw); } catch (e) {}
    netListeners.forEach(function (fn) { try { fn(payload); } catch (e) {} });
  };

  window.AndroidKu = window.YbsBridge = {
    version: "2.0.0",
    isAvailable: function () { return true; },
    reloadTarget: function () { if (root.ui && root.ui.reloadTarget) root.ui.reloadTarget(); },
    network: {
      isConnected: function () { return !!(root.network && root.network.isConnected()); },
      getNetworkType: function () { return root.network ? root.network.getNetworkType() : "none"; },
      isWifiConnected: function () { return !!(root.network && root.network.isWifiConnected()); },
      isMobileDataConnected: function () { return !!(root.network && root.network.isMobileDataConnected()); },
      isVpnActive: function () { return !!(root.network && root.network.isVpnActive()); },
      getSignalStrength: function () { return root.network ? root.network.getSignalStrength() : -1; },
      onChange: function (fn) {
        if (typeof fn === "function") netListeners.push(fn);
        if (root.network && root.network.startNetworkMonitor) root.network.startNetworkMonitor("window.__ybsNetworkEvent");
      }
    },
    audio: {
      voiceToText: function () { return wrapNativePromise(root.audio, "voiceToText", "stt", []); },
      stopVoiceToText: function () { if (root.audio && root.audio.stopVoiceToText) root.audio.stopVoiceToText(); },
      textToVoice: function (text, lang) { return wrapNativePromise(root.audio, "textToVoice", "tts", [String(text || ""), String(lang || "id-ID")]); }
    },
    camera: {
      captureFullExif: function (opts) {
        var q = (opts && opts.quality) ? Number(opts.quality) : 92;
        return wrapNativePromise(root.camera, "captureFullExif", "cam", [q]);
      },
      scanQR: function () { return wrapNativePromise(root.feature, "scanQR", "qr", []); }
    },
    feature: {
      scanQR: function () { return wrapNativePromise(root.feature, "scanQR", "qr", []); },
      getCurrentLocation: function () { return wrapNativePromise(root.feature, "getCurrentLocation", "loc", []); },
      startGeofence: function (id, lat, lng, radiusM) {
        return root.feature ? JSON.parse(root.feature.startGeofence(String(id), Number(lat), Number(lng), Number(radiusM || 100))) : null;
      },
      stopGeofence: function (id) {
        return root.feature ? JSON.parse(root.feature.stopGeofence(String(id))) : null;
      }
    },
    sensor: {
      hasSensor: function (type) { return !!(root.sensor && root.sensor.hasSensor(Number(type))); },
      getAvailableSensors: function () { return root.sensor ? JSON.parse(root.sensor.getAvailableSensors()) : []; },
      getSensorInfo: function (type) { return root.sensor ? JSON.parse(root.sensor.getSensorInfo(Number(type))) : null; },
      isDeviceMoving: function () { return !!(root.sensor && root.sensor.isDeviceMoving()); },
      getMotionIntensity: function () { return root.sensor ? root.sensor.getMotionIntensity() : 0; }
    },
    auth: {
      biometricFingerprint: function (opts) {
        var o = opts || {};
        return wrapNativePromise(root.auth, "biometricFingerprint", "bio", [String(o.title || "Verifikasi Biometrik"), String(o.subtitle || "Tempelkan sidik jari Anda")]);
      },
      getFcmToken: function () { return root.auth ? root.auth.getFcmToken() : ""; },
      subscribeTopic: function (topic) { return wrapNativePromise(root.auth, "subscribeTopic", "fcm_sub", [String(topic)]); }
    },
    printer: {
      listPaired: function () { return JSON.parse(root.printer.escpos.listPaired()); },
      connect: function (mac) { return wrapNativePromise(root.printer.escpos, "connect", "prn_conn", [String(mac)]); },
      printEscPos: function (markup) { return wrapNativePromise(root.printer.escpos, "printEscPos", "prn_esc", [String(markup)]); },
      printZpl: function (zpl) { return wrapNativePromise(root.printer.escpos, "printZpl", "prn_zpl", [String(zpl)]); }
    },
    ui: {
      showToast: function (msg) { if (root.ui && root.ui.showToast) root.ui.showToast(String(msg || "")); },
      setFullscreen: function (enable) { if (root.ui && root.ui.setFullscreen) root.ui.setFullscreen(!!enable); },
      setKeepScreenOn: function (enable) { if (root.ui && root.ui.setKeepScreenOn) root.ui.setKeepScreenOn(!!enable); },
      confirm: function (title, msg) { return wrapNativePromise(root.ui, "showDialog", "dlg", [String(title || ""), String(msg || "")]); }
    }
  };
  try {
    window.dispatchEvent(new CustomEvent("androidkuBridgeReady", { detail: window.AndroidKu }));
    window.dispatchEvent(new CustomEvent("ybsBridgeReady", { detail: window.YbsBridge }));
  } catch (e) {}
})();
