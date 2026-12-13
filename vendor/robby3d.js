/* Robby in 3D – echtzeitberechnet mit three.js (MIT).
   Liest den Zustand der SVG-Figur (#robby: Klassen, Mund, Outfits, Farbe) und zeigt ihn als realistisches 3D-Modell. */
(function () {
  'use strict';
  const T = window.THREE;
  const fig = document.getElementById('robby');
  if (!T || !fig) return;

  const canvas = document.createElement('canvas');
  canvas.id = 'robby3d';
  canvas.setAttribute('role', 'img');
  canvas.setAttribute('aria-label', 'Robby, ein freundlicher 3D-Roboter');
  let renderer;
  try {
    renderer = new T.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'high-performance' });
  } catch (e) { return; }
  if (!renderer.getContext()) return;
  fig.parentNode.insertBefore(canvas, fig);
  document.body.classList.add('r3d');

  const DPR = Math.min(window.devicePixelRatio || 1, 2.5);
  renderer.setPixelRatio(DPR);
  renderer.outputEncoding = T.sRGBEncoding;
  renderer.toneMapping = T.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.08;
  renderer.shadowMap.enabled = true;
  renderer.shadowMap.type = T.PCFSoftShadowMap;
  renderer.physicallyCorrectLights = true;

  const scene = new T.Scene();
  const cam = new T.PerspectiveCamera(30, 320 / 380, 0.1, 100);
  cam.position.set(0, 1.9, 10.6);
  cam.lookAt(0, 1.62, 0);

  /* ---------- Umgebung (Studio-Licht für realistische Spiegelungen) ---------- */
  const pmrem = new T.PMREMGenerator(renderer);
  const env = new T.Scene();
  const room = new T.Mesh(new T.BoxGeometry(24, 14, 24), new T.MeshStandardMaterial({ color: 0x9aa3ad, side: T.BackSide, roughness: 1 }));
  env.add(room);
  function panel(w, h, x, y, z, col, s) {
    const m = new T.Mesh(new T.PlaneGeometry(w, h), new T.MeshBasicMaterial({ color: col }));
    m.material.color.multiplyScalar(s); m.position.set(x, y, z); m.lookAt(0, 1, 0); env.add(m);
  }
  panel(10, 4, 0, 6.5, 4, 0xffffff, 6);      // Softbox oben vorne
  panel(5, 7, -9, 2, 2, 0xfff1d6, 4.5);      // warmes Licht links
  panel(5, 7, 9, 2, -2, 0xd6f4ff, 4.5);      // kühles Licht rechts
  panel(12, 3, 0, 1, -10, 0xffffff, 2.2);    // Kante hinten
  panel(8, 1.5, 0, -6, 4, 0xffd23f, 1.2);    // gelber Boden-Reflex
  scene.environment = pmrem.fromScene(env, 0.035).texture;

  const key = new T.DirectionalLight(0xffffff, 2.6);
  key.position.set(3.5, 7, 6); key.castShadow = true;
  key.shadow.mapSize.set(1024, 1024); key.shadow.radius = 6; key.shadow.bias = -0.0004;
  Object.assign(key.shadow.camera, { left: -3, right: 3, top: 4, bottom: -2, near: 1, far: 20 });
  scene.add(key);
  const rim = new T.DirectionalLight(0x9fe8ff, 1.6); rim.position.set(-5, 3, -4); scene.add(rim);
  scene.add(new T.HemisphereLight(0xffffff, 0xffd23f, 0.55));

  /* ---------- Materialien ---------- */
  const M = {
    paint: new T.MeshPhysicalMaterial({ color: 0xf3f6f8, metalness: 0.05, roughness: 0.32, clearcoat: 1, clearcoatRoughness: 0.06 }),
    chrome: new T.MeshStandardMaterial({ color: 0xe6ecf0, metalness: 1, roughness: 0.16 }),
    satin: new T.MeshStandardMaterial({ color: 0xb9c6cf, metalness: 0.9, roughness: 0.35 }),
    teal: new T.MeshPhysicalMaterial({ color: 0x18b3ab, metalness: 0.25, roughness: 0.28, clearcoat: 0.9, clearcoatRoughness: 0.1 }),
    dark: new T.MeshStandardMaterial({ color: 0x1b1b2f, metalness: 0.2, roughness: 0.55 }),
    red: new T.MeshPhysicalMaterial({ color: 0xe63946, roughness: 0.45, clearcoat: 0.4 }),
    white: new T.MeshPhysicalMaterial({ color: 0xffffff, roughness: 0.7, sheen: 1, sheenColor: new T.Color(0xffffff) }),
    gold: new T.MeshStandardMaterial({ color: 0xffc83d, metalness: 1, roughness: 0.22 }),
    gem: new T.MeshPhysicalMaterial({ color: 0xff4f5e, metalness: 0, roughness: 0.05, transmission: 0.6, thickness: 0.3, clearcoat: 1 }),
    gemB: new T.MeshPhysicalMaterial({ color: 0x3fd6cf, metalness: 0, roughness: 0.05, transmission: 0.6, thickness: 0.3, clearcoat: 1 }),
    bulb: new T.MeshPhysicalMaterial({ color: 0xff4f5e, emissive: 0xff2236, emissiveIntensity: 2, roughness: 0.15, clearcoat: 1 }),
    led: new T.MeshBasicMaterial({ color: 0x8ff8f1 })
  };
  M.teal.envMapIntensity = 0.55; M.red.envMapIntensity = 0.45; M.red.color.set(0xd62839); M.paint.envMapIntensity = 0.9;
  M.led.color.multiplyScalar(2.2);

  /* ---------- Geometrie-Helfer ---------- */
  function rr(w, h, r) {
    const s = new T.Shape(), x = -w / 2, y = -h / 2;
    s.moveTo(x + r, y); s.lineTo(x + w - r, y); s.quadraticCurveTo(x + w, y, x + w, y + r);
    s.lineTo(x + w, y + h - r); s.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
    s.lineTo(x + r, y + h); s.quadraticCurveTo(x, y + h, x, y + h - r);
    s.lineTo(x, y + r); s.quadraticCurveTo(x, y, x + r, y);
    return s;
  }
  function roundedBox(w, h, d, r, mat) {
    const b = Math.min(r * 0.9, d / 2 - 0.01);
    const g = new T.ExtrudeGeometry(rr(w - 2 * b, h - 2 * b, Math.max(0.01, r - b)), { depth: d - 2 * b, bevelEnabled: true, bevelThickness: b, bevelSize: b, bevelSegments: 10, curveSegments: 16 });
    g.translate(0, 0, -(d - 2 * b) / 2);
    g.computeVertexNormals();
    const m = new T.Mesh(g, mat); m.castShadow = true; m.receiveShadow = true; return m;
  }
  function screenPlane(w, h, r, tex) {
    const g = new T.ShapeGeometry(rr(w, h, r), 24);
    const uv = g.attributes.uv; for (let i = 0; i < uv.count; i++) uv.setXY(i, uv.getX(i) / w + 0.5, uv.getY(i) / h + 0.5);
    const mat = new T.MeshPhysicalMaterial({ color: 0x000000, emissive: 0xffffff, emissiveMap: tex, emissiveIntensity: 1.25, roughness: 0.08, metalness: 0, clearcoat: 1, clearcoatRoughness: 0.02 });
    return new T.Mesh(g, mat);
  }
  function canvasTex(w, h) {
    const c = document.createElement('canvas'); c.width = w; c.height = h;
    const t = new T.CanvasTexture(c); t.encoding = T.sRGBEncoding; t.anisotropy = renderer.capabilities.getMaxAnisotropy();
    return { c, x: c.getContext('2d'), t };
  }

  /* ---------- Modell ---------- */
  const robot = new T.Group(); scene.add(robot);
  const bodyG = new T.Group(); robot.add(bodyG);

  // Kopf
  const head = new T.Group(); head.position.y = 2.2; bodyG.add(head);
  head.add(roundedBox(2.05, 1.52, 1.3, 0.42, M.paint));
  const bezel = roundedBox(1.68, 1.16, 0.12, 0.33, M.chrome); bezel.position.z = 0.62; head.add(bezel);
  const face = canvasTex(768, 528);
  const scr = screenPlane(1.54, 1.04, 0.28, face.t); scr.position.z = 0.687; head.add(scr);
  for (const sx of [-1, 1]) {
    const ear = new T.Mesh(new T.CylinderGeometry(0.24, 0.24, 0.32, 40), M.teal); ear.rotation.z = Math.PI / 2; ear.position.set(sx * 1.08, 0, 0); ear.castShadow = true; head.add(ear);
    const cap = new T.Mesh(new T.CylinderGeometry(0.15, 0.15, 0.34, 32), M.chrome); cap.rotation.z = Math.PI / 2; cap.position.set(sx * 1.1, 0, 0); head.add(cap);
    const led = new T.Mesh(new T.SphereGeometry(0.05, 20, 12), M.led); led.position.set(sx * 1.28, 0, 0); head.add(led);
    for (const [bx, by] of [[0.78, 0.58], [0.78, -0.58]]) { const bolt = new T.Mesh(new T.SphereGeometry(0.035, 16, 8), M.satin); bolt.position.set(sx * bx, by, 0.6); head.add(bolt); }
  }
  // Antenne
  const ant = new T.Mesh(new T.CylinderGeometry(0.025, 0.035, 0.5, 16), M.chrome); ant.position.set(0, 1.0, 0); head.add(ant);
  const antBase = new T.Mesh(new T.CylinderGeometry(0.11, 0.14, 0.08, 32), M.satin); antBase.position.set(0, 0.78, 0); head.add(antBase);
  const bulb = new T.Mesh(new T.SphereGeometry(0.13, 32, 20), M.bulb); bulb.position.set(0, 1.3, 0); head.add(bulb);
  const bulbLight = new T.PointLight(0xff4f5e, 1.2, 2.5, 2); bulbLight.position.copy(bulb.position); head.add(bulbLight);

  // Hals
  const neck = new T.Mesh(new T.CylinderGeometry(0.26, 0.3, 0.26, 40), M.satin); neck.position.y = 1.38; neck.castShadow = true; bodyG.add(neck);
  for (let i = 0; i < 3; i++) { const r = new T.Mesh(new T.TorusGeometry(0.29, 0.012, 8, 48), M.chrome); r.rotation.x = Math.PI / 2; r.position.y = 1.29 + i * 0.08; bodyG.add(r); }

  // Körper
  const body = roundedBox(1.62, 1.18, 1.1, 0.4, M.paint); body.position.y = 0.72; bodyG.add(body);
  const chestBezel = roundedBox(1.02, 0.66, 0.08, 0.17, M.chrome); chestBezel.position.set(0, 0.8, 0.54); bodyG.add(chestBezel);
  const chest = canvasTex(512, 320);
  const chestScr = screenPlane(0.92, 0.56, 0.13, chest.t); chestScr.position.set(0, 0.8, 0.587); bodyG.add(chestScr);
  for (const [lx, col] of [[-0.6, 0xff4f5e], [0.6, 0xffd23f]]) {
    const l = new T.Mesh(new T.SphereGeometry(0.06, 20, 12), new T.MeshBasicMaterial({ color: new T.Color(col).multiplyScalar(1.8) })); l.position.set(lx, 0.32, 0.55); bodyG.add(l);
  }

  // Arme (Drehpunkt an der Schulter)
  function arm(side) {
    const pivot = new T.Group(); pivot.position.set(side * 0.86, 1.06, 0); bodyG.add(pivot);
    const sh = new T.Mesh(new T.SphereGeometry(0.17, 32, 20), M.satin); sh.castShadow = true; pivot.add(sh);
    const up = new T.Mesh(new T.CapsuleGeometry(0.1, 0.42, 8, 24), M.chrome); up.position.set(side * 0.12, -0.32, 0); up.rotation.z = side * 0.35; up.castShadow = true; pivot.add(up);
    const elbow = new T.Mesh(new T.SphereGeometry(0.12, 24, 16), M.satin); elbow.position.set(side * 0.24, -0.6, 0); pivot.add(elbow);
    const fore = new T.Group(); fore.position.copy(elbow.position); pivot.add(fore);
    const lo = new T.Mesh(new T.CapsuleGeometry(0.09, 0.32, 8, 24), M.chrome); lo.position.set(side * 0.05, -0.24, 0.05); lo.castShadow = true; fore.add(lo);
    const hand = new T.Mesh(new T.SphereGeometry(0.19, 32, 24), M.teal); hand.position.set(side * 0.08, -0.5, 0.06); hand.castShadow = true; fore.add(hand);
    return { pivot, fore };
  }
  const armL = arm(-1), armR = arm(1);

  // Düse + Flamme
  const jet = new T.Mesh(new T.CylinderGeometry(0.3, 0.2, 0.28, 40, 1, true), M.satin); jet.position.y = -0.0; jet.castShadow = true; bodyG.add(jet);
  const jetIn = new T.Mesh(new T.CylinderGeometry(0.19, 0.19, 0.05, 32), new T.MeshBasicMaterial({ color: new T.Color(0xffb347).multiplyScalar(2) })); jetIn.position.y = -0.13; bodyG.add(jetIn);
  const flameTex = canvasTex(64, 256);
  (function () { const x = flameTex.x, g = x.createLinearGradient(0, 0, 0, 256); g.addColorStop(0, 'rgba(255,250,210,1)'); g.addColorStop(0.3, 'rgba(255,210,63,.95)'); g.addColorStop(0.7, 'rgba(255,120,40,.6)'); g.addColorStop(1, 'rgba(255,60,80,0)'); x.fillStyle = g; x.fillRect(0, 0, 64, 256); flameTex.t.needsUpdate = true; })();
  const flame = new T.Mesh(new T.ConeGeometry(0.17, 0.75, 32, 1, true), new T.MeshBasicMaterial({ map: flameTex.t, transparent: true, blending: T.AdditiveBlending, depthWrite: false, side: T.DoubleSide }));
  flame.rotation.x = Math.PI; flame.position.y = -0.52; bodyG.add(flame);
  const flameLight = new T.PointLight(0xff9a3c, 2, 3, 2); flameLight.position.y = -0.6; bodyG.add(flameLight);

  // Boden-Schatten
  const ground = new T.Mesh(new T.PlaneGeometry(12, 12), new T.ShadowMaterial({ opacity: 0.22 }));
  ground.rotation.x = -Math.PI / 2; ground.position.y = -1.05; ground.receiveShadow = true; scene.add(ground);

  /* ---------- Outfits ---------- */
  const outfit = {};
  function addOutfit(id, parent, build) { const g = new T.Group(); build(g); g.visible = false; parent.add(g); outfit[id] = g; }
  addOutfit('brille', head, g => {
    for (const sx of [-0.36, 0.36]) { const r = new T.Mesh(new T.TorusGeometry(0.27, 0.035, 16, 48), M.dark); r.position.set(sx, 0.02, 0.78); g.add(r);
      const gl = new T.Mesh(new T.CircleGeometry(0.26, 40), new T.MeshPhysicalMaterial({ color: 0xffffff, transmission: 1, roughness: 0, thickness: 0.05, transparent: true, opacity: 0.25 })); gl.position.set(sx, 0.02, 0.77); g.add(gl); }
    const br = new T.Mesh(new T.CylinderGeometry(0.03, 0.03, 0.2, 12), M.dark); br.rotation.z = Math.PI / 2; br.position.set(0, 0.06, 0.78); g.add(br);
  });
  addOutfit('fliege', bodyG, g => {
    for (const sx of [-1, 1]) { const c = new T.Mesh(new T.ConeGeometry(0.16, 0.3, 4), M.red); c.rotation.z = sx * Math.PI / 2; c.position.set(sx * 0.15, 1.3, 0.38); g.add(c); }
    const k = new T.Mesh(new T.SphereGeometry(0.07, 16, 12), M.red); k.position.set(0, 1.3, 0.4); g.add(k);
  });
  addOutfit('schal', bodyG, g => {
    const t = new T.Mesh(new T.TorusGeometry(0.42, 0.13, 20, 48), M.red); t.rotation.x = Math.PI / 2; t.position.y = 1.32; t.castShadow = true; g.add(t);
    const e = roundedBox(0.26, 0.62, 0.1, 0.04, M.red); e.position.set(0.32, 1.0, 0.5); e.rotation.z = 0.15; g.add(e);
    for (let i = 0; i < 4; i++) { const s = new T.Mesh(new T.TorusGeometry(0.42, 0.135, 8, 48, 0.12), M.white); s.rotation.x = Math.PI / 2; s.rotation.z = i * 1.57; s.position.y = 1.32; g.add(s); }
  });
  addOutfit('party', head, g => {
    const c = new T.Mesh(new T.ConeGeometry(0.42, 1.0, 48), new T.MeshPhysicalMaterial({ color: 0x3fd6cf, roughness: 0.35, clearcoat: 0.6 })); c.position.y = 1.25; c.castShadow = true; g.add(c);
    const p = new T.Mesh(new T.SphereGeometry(0.13, 24, 16), new T.MeshPhysicalMaterial({ color: 0xffd23f, roughness: 0.8, sheen: 1 })); p.position.y = 1.8; g.add(p);
  });
  addOutfit('kopfhoerer', head, g => {
    const band = new T.Mesh(new T.TorusGeometry(1.13, 0.07, 16, 64, Math.PI), M.dark); band.position.y = 0.05; g.add(band);
    for (const sx of [-1, 1]) { const cup = new T.Mesh(new T.CylinderGeometry(0.36, 0.36, 0.24, 40), M.red); cup.rotation.z = Math.PI / 2; cup.position.set(sx * 1.2, 0, 0); cup.castShadow = true; g.add(cup); }
  });
  addOutfit('mutze', head, g => {
    const h = new T.Mesh(new T.SphereGeometry(0.98, 48, 24, 0, Math.PI * 2, 0, Math.PI / 2), M.red); h.scale.set(1.05, 0.75, 0.75); h.position.y = 0.72; h.castShadow = true; g.add(h);
    const rim = new T.Mesh(new T.TorusGeometry(1.0, 0.13, 16, 64), M.white); rim.rotation.x = Math.PI / 2; rim.scale.set(1.05, 0.72, 1); rim.position.y = 0.72; g.add(rim);
    const pom = new T.Mesh(new T.SphereGeometry(0.22, 24, 16), M.white); pom.position.y = 1.5; g.add(pom);
  });
  addOutfit('zylinder', head, g => {
    const brim = new T.Mesh(new T.CylinderGeometry(0.85, 0.85, 0.06, 48), M.dark); brim.position.y = 0.8; g.add(brim);
    const top = new T.Mesh(new T.CylinderGeometry(0.55, 0.55, 0.8, 48), M.dark); top.position.y = 1.2; top.castShadow = true; g.add(top);
    const band = new T.Mesh(new T.CylinderGeometry(0.56, 0.56, 0.14, 48), M.red); band.position.y = 0.9; g.add(band);
  });
  addOutfit('krone', head, g => {
    const ring = new T.Mesh(new T.CylinderGeometry(0.72, 0.72, 0.28, 48, 1, true), M.gold); ring.position.y = 0.92; g.add(ring);
    for (let i = 0; i < 8; i++) { const a = i / 8 * Math.PI * 2; const sp = new T.Mesh(new T.ConeGeometry(0.12, 0.32, 16), M.gold); sp.position.set(Math.sin(a) * 0.72, 1.2, Math.cos(a) * 0.72); g.add(sp);
      const b = new T.Mesh(new T.SphereGeometry(0.05, 12, 8), M.gold); b.position.set(Math.sin(a) * 0.72, 1.38, Math.cos(a) * 0.72); g.add(b); }
    for (const [a, m] of [[0, M.gem], [Math.PI / 2, M.gemB], [-Math.PI / 2, M.gemB]]) { const gm = new T.Mesh(new T.OctahedronGeometry(0.09), m); gm.position.set(Math.sin(a) * 0.74, 0.92, Math.cos(a) * 0.74); g.add(gm); }
  });

  /* ---------- Effekte: Zzz, Funkeln, Konfetti ---------- */
  function textSprite(txt, col, size) {
    const t = canvasTex(128, 128); t.x.font = '900 96px Fredoka, Nunito, sans-serif'; t.x.textAlign = 'center'; t.x.textBaseline = 'middle';
    t.x.lineWidth = 10; t.x.strokeStyle = '#1b1b2f'; t.x.strokeText(txt, 64, 70); t.x.fillStyle = col; t.x.fillText(txt, 64, 70); t.t.needsUpdate = true;
    const s = new T.Sprite(new T.SpriteMaterial({ map: t.t, transparent: true, depthWrite: false })); s.scale.setScalar(size); return s;
  }
  const zzz = [textSprite('Z', '#ffffff', 0.5), textSprite('z', '#ffffff', 0.38), textSprite('z', '#ffffff', 0.28)];
  zzz.forEach(s => { s.visible = false; scene.add(s); });
  const sparks = [0, 1, 2, 3].map(() => { const s = textSprite('✦', '#ffd23f', 0.45); s.visible = false; scene.add(s); return s; });
  const CONF = 90, confGeo = new T.PlaneGeometry(0.08, 0.14);
  const conf = new T.InstancedMesh(confGeo, new T.MeshStandardMaterial({ side: T.DoubleSide, roughness: 0.4, metalness: 0.3 }), CONF);
  const confCols = [0xff4f5e, 0xffd23f, 0x3fd6cf, 0xa678ff, 0x6ee07a, 0x5aa9ff];
  const confState = []; const dummy = new T.Object3D();
  for (let i = 0; i < CONF; i++) { conf.setColorAt(i, new T.Color(confCols[i % confCols.length])); confState.push({ p: new T.Vector3(), v: new T.Vector3(), r: new T.Vector3(), w: new T.Vector3() }); }
  conf.visible = false; scene.add(conf);
  let confT = -1;
  function startConfetti() { confT = 0; conf.visible = true; confState.forEach(c => { c.p.set((Math.random() - 0.5) * 4, 3.4 + Math.random() * 1.5, (Math.random() - 0.5) * 2); c.v.set((Math.random() - 0.5) * 0.6, -1 - Math.random(), (Math.random() - 0.5) * 0.4); c.r.set(Math.random() * 6, Math.random() * 6, Math.random() * 6); c.w.set(Math.random() * 6, Math.random() * 6, Math.random() * 6); }); }

  /* ---------- Gesicht & Brust zeichnen ---------- */
  function expression() {
    const d = (document.getElementById('mouth') || {}).getAttribute ? document.getElementById('mouth').getAttribute('d') || '' : '';
    if (/q16 -12/.test(d)) return 'traurig';
    if (/a8 9/.test(d)) return 'ueberrascht';
    if (/q22 30/.test(d)) return 'lachen';
    if (/q14 4/.test(d)) return 'nachdenklich';
    if (fig.classList.contains('traurig')) return 'traurig';
    return 'froh';
  }
  let blinkT = 2 + Math.random() * 3, blink = 0;
  function drawFace(t, st) {
    const x = face.x, W = 768, H = 528;
    const bg = x.createRadialGradient(W * 0.38, H * 0.3, 40, W * 0.5, H * 0.5, W * 0.75);
    bg.addColorStop(0, '#2f3d7a'); bg.addColorStop(0.55, '#161d4a'); bg.addColorStop(1, '#070a22');
    x.fillStyle = bg; x.fillRect(0, 0, W, H);
    x.globalAlpha = 0.06; x.fillStyle = '#fff'; for (let y = (t * 30) % 6; y < H; y += 6) x.fillRect(0, y, W, 2); x.globalAlpha = 1;
    const ex = st.expr, sleepy = st.sleepy;
    // Augen
    let lid = 1; if (blink > 0) lid = Math.abs(Math.cos(blink * Math.PI)); if (sleepy) lid = 0.28; if (ex === 'lachen') lid = Math.min(lid, 0.55);
    const big = st.wow ? 1.18 : 1;
    let px = 0, py = 0;
    if (st.thinking) { px = 12; py = -22; } else if (st.searching) { px = Math.sin(t * 3) * 26; } else { px = st.look.x * 14; py = st.look.y * 10; }
    for (const ex0 of [W * 0.33, W * 0.67]) {
      const cy = H * 0.42, rx = 78 * big, ry = 92 * big * lid;
      const glow = x.createRadialGradient(ex0, cy, 10, ex0, cy, 160); glow.addColorStop(0, 'rgba(127,246,239,.45)'); glow.addColorStop(1, 'rgba(127,246,239,0)');
      x.fillStyle = glow; x.fillRect(ex0 - 170, cy - 170, 340, 340);
      if (ry < 6) { x.strokeStyle = '#8ff8f1'; x.lineWidth = 10; x.lineCap = 'round'; x.beginPath(); x.moveTo(ex0 - rx, cy); x.quadraticCurveTo(ex0, cy + 22, ex0 + rx, cy); x.stroke(); continue; }
      const eg = x.createRadialGradient(ex0 - 20, cy - 25, 10, ex0, cy, rx * 1.2); eg.addColorStop(0, '#effffe'); eg.addColorStop(0.45, '#8ff8f1'); eg.addColorStop(1, '#22bdb4');
      x.save(); x.beginPath(); x.ellipse(ex0, cy, rx, ry, 0, 0, Math.PI * 2); x.fillStyle = eg; x.fill(); x.clip();
      const pr = (st.wow ? 26 : 38);
      x.fillStyle = '#070a22'; x.beginPath(); x.arc(ex0 + px + 10, cy + py + 12, pr, 0, Math.PI * 2); x.fill();
      x.fillStyle = '#25358a'; x.beginPath(); x.arc(ex0 + px + 10, cy + py + 12, pr * 0.5, 0, Math.PI * 2); x.fill();
      x.fillStyle = '#fff'; x.beginPath(); x.arc(ex0 + px + 24, cy + py - 6, pr * 0.38, 0, Math.PI * 2); x.fill();
      x.globalAlpha = 0.8; x.beginPath(); x.arc(ex0 + px - 2, cy + py + 26, pr * 0.16, 0, Math.PI * 2); x.fill(); x.globalAlpha = 1;
      x.restore();
    }
    // Augenbrauen
    x.strokeStyle = '#8ff8f1'; x.lineWidth = 14; x.lineCap = 'round';
    const brow = (a, b2) => { for (const s of [-1, 1]) { const cx = W / 2 + s * W * 0.17; x.beginPath(); x.moveTo(cx - 70, H * 0.2 + (s < 0 ? a : b2)); x.quadraticCurveTo(cx, H * 0.14 + (a + b2) / 2, cx + 70, H * 0.2 + (s < 0 ? b2 : a)); x.stroke(); } };
    if (ex === 'traurig') brow(-8, 22); else if (ex === 'ueberrascht' || st.wow) brow(-30, -30); else if (ex === 'nachdenklich') brow(6, -16);
    // Wangen
    for (const cx of [W * 0.18, W * 0.82]) { const c = x.createRadialGradient(cx, H * 0.66, 4, cx, H * 0.66, 70); c.addColorStop(0, 'rgba(255,110,130,.75)'); c.addColorStop(1, 'rgba(255,110,130,0)'); x.fillStyle = c; x.fillRect(cx - 80, H * 0.66 - 60, 160, 120); }
    // Mund
    const mx = W / 2, my = H * 0.72; let open = 0;
    if (st.talking) open = 0.35 + 0.65 * Math.abs(Math.sin(t * 17)) * (0.6 + 0.4 * Math.sin(t * 5.3));
    x.fillStyle = '#ff4f5e'; x.strokeStyle = '#8ff8f1'; x.lineWidth = 7; x.lineJoin = 'round';
    x.beginPath();
    if (st.talking) { x.ellipse(mx, my + 6, 64, 10 + open * 42, 0, 0, Math.PI * 2); }
    else if (ex === 'traurig') { x.moveTo(mx - 58, my + 30); x.quadraticCurveTo(mx, my - 22, mx + 58, my + 30); x.quadraticCurveTo(mx, my + 2, mx - 58, my + 30); }
    else if (ex === 'ueberrascht' || st.wow) { x.ellipse(mx, my + 8, 30, 38, 0, 0, Math.PI * 2); }
    else if (ex === 'lachen' || st.love) { x.moveTo(mx - 88, my - 12); x.quadraticCurveTo(mx, my + 110, mx + 88, my - 12); x.closePath(); }
    else if (ex === 'nachdenklich') { x.moveTo(mx - 50, my + 10); x.quadraticCurveTo(mx, my + 22, mx + 50, my - 6); x.quadraticCurveTo(mx, my + 10, mx - 50, my + 10); }
    else { x.moveTo(mx - 72, my - 6); x.quadraticCurveTo(mx, my + 66, mx + 72, my - 6); x.quadraticCurveTo(mx, my + 20, mx - 72, my - 6); }
    x.fill(); x.stroke();
    if (ex === 'lachen' && !st.talking) { x.fillStyle = '#ff9aa6'; x.beginPath(); x.ellipse(mx, my + 52, 34, 14, 0, 0, Math.PI * 2); x.fill(); }
    // Glanz
    const gl = x.createLinearGradient(0, 0, W * 0.6, H * 0.6); gl.addColorStop(0, 'rgba(255,255,255,.16)'); gl.addColorStop(0.35, 'rgba(255,255,255,0)'); x.fillStyle = gl; x.fillRect(0, 0, W, H);
    face.t.needsUpdate = true;
  }
  function drawChest(t, st) {
    const x = chest.x, W = 512, H = 320;
    const g = x.createLinearGradient(0, 0, W, H); g.addColorStop(0, st.col1); g.addColorStop(1, st.col2); x.fillStyle = g; x.fillRect(0, 0, W, H);
    x.globalAlpha = 0.08; x.fillStyle = '#fff'; for (let y = 0; y < H; y += 6) x.fillRect(0, y, W, 2); x.globalAlpha = 1;
    if (st.love) {
      const s = 1 + 0.12 * Math.sin(t * 10); x.save(); x.translate(W / 2, H / 2 + 10); x.scale(s * 5.2, s * 5.2);
      x.fillStyle = '#ff4f5e'; x.strokeStyle = '#fff'; x.lineWidth = 1.2; x.beginPath(); x.moveTo(0, 10); x.bezierCurveTo(-18, -2, -12, -18, 0, -8); x.bezierCurveTo(12, -18, 18, -2, 0, 10); x.fill(); x.stroke(); x.restore();
    } else {
      const n = 9, sp = st.talking ? 13 : 3.2;
      for (let i = 0; i < n; i++) {
        const h = (0.3 + 0.7 * Math.abs(Math.sin(t * sp + i * 1.7) * Math.cos(t * sp * 0.37 + i))) * (H * 0.62);
        const bx = 56 + i * ((W - 112) / (n - 1)) - 16;
        x.fillStyle = 'rgba(255,255,255,.92)'; x.beginPath(); if (x.roundRect) x.roundRect(bx, H * 0.82 - h, 32, h, 12); else x.rect(bx, H * 0.82 - h, 32, h); x.fill();
      }
    }
    chest.t.needsUpdate = true;
  }

  /* ---------- Zustand aus der SVG-Figur lesen ---------- */
  const look = { x: 0, y: 0, tx: 0, ty: 0 };
  window.addEventListener('pointermove', e => { const r = canvas.getBoundingClientRect(); look.tx = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / 300)); look.ty = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height * 0.35)) / 300)); }, { passive: true });
  canvas.addEventListener('click', () => fig.dispatchEvent(new MouseEvent('click', { bubbles: true })));
  function state() {
    const c = fig.classList, s1 = document.getElementById('c1'), s2 = document.getElementById('c2');
    return {
      talking: c.contains('talking'), thinking: c.contains('thinking'), searching: c.contains('searching'), happy: c.contains('happy'),
      sleepy: c.contains('sleepy'), dance: c.contains('dance'), party: c.contains('party'), wow: c.contains('wow'), love: c.contains('love'),
      expr: expression(), look,
      col1: s1 ? s1.getAttribute('stop-color') : '#22c3bb', col2: s2 ? s2.getAttribute('stop-color') : '#0b7f7a'
    };
  }
  let lastCol = '';

  /* ---------- Größe ---------- */
  function resize() {
    const w = canvas.clientWidth || 300, h = canvas.clientHeight || Math.round(w * 380 / 320);
    renderer.setSize(w, h, false); cam.aspect = w / h; cam.updateProjectionMatrix();
  }
  new ResizeObserver(resize).observe(canvas); resize();

  /* ---------- Animation ---------- */
  const clock = new T.Clock(); let t = 0, partyWas = false, frame = 0;
  const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  function lerp(a, b, k) { return a + (b - a) * k; }
  function loop() {
    requestAnimationFrame(loop);
    if (document.hidden) return;
    const dt = Math.min(clock.getDelta(), 0.05); t += reduce ? dt * 0.3 : dt;
    const st = state();
    if (st.col1 !== lastCol) { lastCol = st.col1; M.teal.color.set(st.col1); }
    for (const id in outfit) { const el = document.getElementById('o-' + id); outfit[id].visible = !!el && !el.hasAttribute('hidden'); }
    look.x = lerp(look.x, look.tx, 0.06); look.y = lerp(look.y, look.ty, 0.06);
    // Blinzeln
    blinkT -= dt; if (blinkT <= 0 && blink <= 0) { blink = 1; blinkT = 2.5 + Math.random() * 4; }
    if (blink > 0) { blink -= dt * 7; if (blink < 0) blink = 0; }
    // Körperbewegung
    let y = Math.sin(t * 1.9) * 0.09, rz = 0, ry = look.x * 0.18, rx = look.y * 0.06;
    let aL = -0.1, aR = 0.1, fL = 0, fR = 0;
    if (st.sleepy) { y = Math.sin(t * 0.9) * 0.05 - 0.05; rz = 0.08; rx = 0.12; ry = 0; }
    if (st.happy) { aR = 2.4 + Math.sin(t * 14) * 0.35; fR = -0.4; }
    if (st.dance) { rz = Math.sin(t * 7) * 0.18; y += Math.abs(Math.sin(t * 7)) * 0.18; aL = -1.6 - Math.sin(t * 14) * 0.6; aR = 1.6 + Math.sin(t * 14 + 1) * 0.6; ry = Math.sin(t * 3.5) * 0.4; }
    if (st.party) { y += Math.abs(Math.sin(t * 7.5)) * 0.45; aL = -2.7 - Math.sin(t * 15) * 0.25; aR = 2.7 + Math.sin(t * 15) * 0.25; fL = 0.3; fR = -0.3; }
    if (st.thinking || st.searching) { aR = 0.9; fR = -2.0; }
    robot.position.y = lerp(robot.position.y, y, 0.25);
    robot.rotation.z = lerp(robot.rotation.z, rz, 0.15); robot.rotation.y = lerp(robot.rotation.y, ry, 0.08);
    head.rotation.x = lerp(head.rotation.x, rx, 0.1); head.rotation.z = lerp(head.rotation.z, st.thinking ? 0.12 : 0, 0.08);
    armL.pivot.rotation.z = lerp(armL.pivot.rotation.z, aL, 0.18); armR.pivot.rotation.z = lerp(armR.pivot.rotation.z, aR, 0.18);
    armL.fore.rotation.z = lerp(armL.fore.rotation.z, fL, 0.18); armR.fore.rotation.z = lerp(armR.fore.rotation.z, fR, 0.18);
    // Flamme & Lichter
    const fl = st.sleepy ? 0.45 : 1; flame.scale.set(1 + Math.sin(t * 40) * 0.08, fl * (0.9 + Math.sin(t * 33) * 0.15 + Math.random() * 0.06), 1);
    flameLight.intensity = (1.6 + Math.random() * 0.8) * fl;
    const pulse = st.thinking || st.searching ? 0.5 + 0.5 * Math.sin(t * 12) : 0.75 + 0.25 * Math.sin(t * 2.5);
    M.bulb.emissiveIntensity = 0.8 + pulse * 2.2; bulbLight.intensity = 0.4 + pulse * 1.4;
    // Effekte
    zzz.forEach((s, i) => { s.visible = st.sleepy; if (st.sleepy) { const k = (t * 0.45 + i / 3) % 1; s.position.set(1.3 + k * 0.9, 3.0 + k * 1.3, 0.3); s.material.opacity = Math.sin(k * Math.PI); } });
    sparks.forEach((s, i) => { s.visible = st.wow; if (st.wow) { const a = i / 4 * Math.PI * 2 + t * 1.5; s.position.set(Math.cos(a) * 1.7, 2.3 + Math.sin(a) * 1.0, 0.6); s.material.rotation = t * 3 + i; s.scale.setScalar(0.3 + 0.15 * Math.sin(t * 9 + i)); } });
    if (st.party && !partyWas) startConfetti(); partyWas = st.party;
    if (confT >= 0) { confT += dt; confState.forEach((c, i) => { c.v.y -= dt * 0.6; c.p.addScaledVector(c.v, dt); c.p.x += Math.sin(t * 3 + i) * dt * 0.3; c.r.addScaledVector(c.w, dt);
        dummy.position.copy(c.p); dummy.rotation.set(c.r.x, c.r.y, c.r.z); dummy.updateMatrix(); conf.setMatrixAt(i, dummy.matrix); });
      conf.instanceMatrix.needsUpdate = true; if (confT > 3.5) { confT = -1; conf.visible = false; } }
    // Bildschirme (Gesicht jedes Bild, Brust jedes 2.)
    drawFace(t, st); if ((frame++ & 1) === 0) drawChest(t, st);
    renderer.render(scene, cam);
  }
  loop();
})();
