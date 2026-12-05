M22f: edith.glb (white-hair cyber girl, 13k tris, skinned) aur friday.glb (robot girl ka sir + hair wires, 93k tris) ASLI downloaded models hain,
chhote kiye hue (textures 1024px JPEG) aur 3 animations ke saath: "Idle", "Talk" (bolte waqt), "Work" (kaam/soch ke waqt). App naam se chunti hai.
Baaki 6 (jarvis, ultron, vision, karen, dume, u) abhi hologram-insaan hain (tools/models_hologram/ mein purane + tools/models_symbols/).
Naya model lagana ho to: .glb mein animations ka naam Idle/Talk/Work rakhiye (ya koi bhi; bina naam wale par pehli animation Idle ban jati hai).
-----------------------------------------------------------------------------------------------------------------

M22e: ab 8 HOLOGRAM-INSAAN .glb hain (transparent chamakta insaani sharir + glowing lines + holo-platform; tools/gen_humanoids.py).
Purane pratik-wale (globe/gem/crystal...) tools/models_symbols/ mein rakhe hain.
Photo-real chehra/skin nahi: uske liye image-to-3D tool (docs/GLB_PROMPTS.md).

(Purani note) M22c: is folder mein ab 8 STYLIZED .glb pehle se hain (tools/gen_models.py se bane: Jarvis globe-orbits, Friday rings+bars,
Ultron gem, Vision crystal, Karen lotus, Dum-E helmet, U letter, Edith shield+lock). Ye photo-jaise insaani model NAHI hain;
Blender/AI-3D tool se apna .glb banakar SAME naam se rakhiye, wo in par bhaari padega.
-----------------------------------------------------------------------------------------------------------------

Apne 3D models yahan rakhiye (Realistic 3D mode ke liye)  [M22: ab Filament GPU engine]
==================================================================================

File ka naam: <kirdar>.glb  (binary glTF 2.0)
    jarvis.glb  friday.glb  edith.glb  vision.glb  ultron.glb  dume.glb  u.glb  karen.glb

Kya chalta hai (M22, Google Filament se):
- .glb ke material (PBR: baseColor, metallic, roughness, emissive) aur EMBEDDED texture chalte hain.
- Model ko GPU roshni milti hai (saamne se halki, kirdar ke rang ki kinaare ki roshni).
- Piche ka hissa paardarshi: screen ka rang dikhta hai.
- Model apne-aap beech mein aur dibbe mein fit hota hai, size ki chinta nahi. Dheere left-right jhoomta hai,
  bolte waqt halka sa phoolta hai.
- Abhi NAHI: skin/animation (model theher hue rehta hai), alag .bin/.png files (sab kuch .glb ke andar embedded rakhiye).

Sujhav:
- Mobile ke liye 20k-60k triangles theek hain; texture 1024x1024 ya kam rakhiye (APK bhaari na ho).
- Blender se: File > Export > glTF 2.0 > Format "glTF Binary (.glb)", "Apply Modifiers" ON.
- Model ka mooh +Z ki taraf (glTF ka normal tareeka) hona chahiye.

Fallback: .glb na ho, phone kamzor ho, ya Filament shuru na ho to app purana built-in 3D dikhata hai.
Command Center ki "Filament" wali pankti batati hai ki chal raha hai ya kyon ruka. Agar app Filament mein atak kar band
hui thi to Filament apne-aap band rehta hai; us pankti par dabaiye to phir chalu.
