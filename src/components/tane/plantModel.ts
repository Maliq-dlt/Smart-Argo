import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js'
import { MARK_STEM, MARK_FILL, MARK_FACE, MARK_EYES, MARK_BRIM } from './brandPaths'
import * as T from 'three'
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js'

const V = T.Vector3
const tau = Math.PI * 2

// A botanical illustration, not a reconstruction of a sensor scan.
export function mountPlant(canvas: HTMLCanvasElement, onFrame: () => void, onLost: () => void) {
  // Only present a completed frame. Resizing WebGL or replacing the scene cannot
  // clear the visible pot while shaders, shadows or the next model are prepared.
  const output = canvas.getContext('2d')
  const buffer = document.createElement('canvas')
  const gl = buffer.getContext('webgl2', { alpha: true, antialias: true })
  if (!gl || !output) throw new Error('Plant renderer unavailable')
  const renderer = new T.WebGLRenderer({ canvas:buffer, context:gl, alpha:true, antialias:true })
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.6))
  renderer.shadowMap.enabled=true
  renderer.shadowMap.type=T.PCFShadowMap
  const scene = new T.Scene()
  const camera = new T.OrthographicCamera(-2,2,2,-2,.1,40)
  let plant = new T.Group()
  scene.add(new T.HemisphereLight(0xfffbd9,0x8c7646,1.52))
  function lamp(color:number, energy:number, x:number, y:number, z:number) {
    const light = new T.DirectionalLight(color,energy)
    light.position.set(x,y,z)
    scene.add(light)
    return light
  }
  const sun=lamp(0xffefd2,2.7,-4,6,3)
  sun.castShadow=true
  sun.shadow.mapSize.set(1024,1024)
  sun.shadow.normalBias=.012
  sun.shadow.bias=-.0004
  Object.assign(sun.shadow.camera,{left:-2.7,right:2.7,top:4,bottom:-1,far:16})
  sun.shadow.camera.updateProjectionMatrix()
  lamp(0xffecd6,2.15,3,3,-4)
  lamp(0xeaf3ff,1.18,2,0,4)

  function buildPlant(species:number,day:number) {
    const plant=new T.Group()
    const material = (color:number,shine=12) => new T.MeshPhongMaterial({
      color, shininess:shine, specular:shine>20?0x676450:0x151b0c, side:T.DoubleSide
    })
    const stem = material(0x557123), ivory = material(0xfff7d9)
    const sphere = new T.SphereGeometry(1,14,9)
    function put(geo:T.BufferGeometry, mat:T.Material, position=new V()) {
      const mesh = new T.Mesh(geo,mat)
      mesh.position.copy(position)
      mesh.castShadow=true
      mesh.receiveShadow=true
      plant.add(mesh)
      return mesh
    }
    function ball(p:T.Vector3,x:number,y:number,z:number,mat:T.Material) {
      const m = put(sphere,mat,p)
      m.scale.set(x,y,z)
      return m
    }
    function branch(points:T.Vector3[],r:number,mat=stem) {
      put(new T.TubeGeometry(new T.CatmullRomCurve3(points),10,r,6,false),mat)
    }
    // Wheel-thrown clay with a rolled rim, slip lines and grain.
    const grain=new Uint8Array(512*512*4)
    let seed=1729
    const random=()=>((seed=Math.imul(seed,1664525)+1013904223>>>0)/4294967296)
    for(let i=0;i<grain.length;i+=4){
      const y=i>>11
      const v=204+random()*38+6*Math.sin(y*.84)+3*Math.sin(y*.19)
      grain.set([v,v,v,255],i)
    }
    // Stamp the same Nagi artwork as the navigation into the clay before wrapping.
    const seal=document.createElement('canvas')
    seal.width=seal.height=512
    const ctx=seal.getContext('2d')
    if (ctx) {
      const data=ctx.createImageData(512,512)
      data.data.set(grain)
      ctx.putImageData(data,0,0)
      ctx.translate(227,266)
      ctx.scale(.34,-1.07)
      ctx.fillStyle='#796352'
      ctx.fill(new Path2D(MARK_FACE))
      ctx.fillStyle='#ffe5bf'
      ctx.fill(new Path2D(MARK_EYES))
      ctx.fillStyle='#9f8568'
      ctx.fill(new Path2D(MARK_FILL))
      ctx.lineWidth=4
      ctx.strokeStyle='#ffe5bf'
      ctx.stroke(new Path2D(MARK_BRIM))
      ctx.stroke(new Path2D(MARK_STEM))
      grain.set(ctx.getImageData(0,0,512,512).data)
    }
    const clay=new T.DataTexture(grain,512,512)
    clay.wrapS=T.RepeatWrapping
    clay.magFilter=T.LinearFilter
    clay.minFilter=T.LinearMipmapLinearFilter
    clay.generateMipmaps=true
    clay.needsUpdate=true
    const onion=species===2
    const ceramic=new T.MeshStandardMaterial({color:onion?0x284833:0xc3683c,roughness:.81,map:clay,bumpMap:clay,bumpScale:.012,side:T.DoubleSide})
    const profile = onion
      ? [[0,0],[.54,0],[.57,.02],[.585,.065],[.70,.855],[.705,.9],[.69,.93],[.649,.93],[.64,.9],[.64,.85]]
      : [[0,0],[.46,0],[.485,.025],[.49,.055],[.639,.715],[.73,.725],[.748,.755],[.755,.99],[.745,1.01],[.68,1.01],[.66,.995],[.655,.88]]
    const cut=1.03, sn=Math.sin(cut), cs=Math.cos(cut)
    const pot=new T.LatheGeometry(profile.map(([x,y])=>new T.Vector2(x,y)),96,cut,tau-2*cut)
    for(let i=0;i<pot.attributes.uv.count;i++) pot.attributes.uv.setY(i,pot.attributes.position.getY(i)/1.02)
    put(pot,ceramic)
    // Join the cut edges to the soil face rather than drawing a flat decal on the pot.
    const earth=material(0x69432b)
    const soilTop=onion ? .86:.91
    const radius=(y:number)=>onion ? .51+.145*y:.405+.24*y
    function strip(rows:number[][],mat:T.Material) {
      const g=new T.BufferGeometry()
      g.setAttribute('position',new T.Float32BufferAttribute(rows.flat(),3))
      const ids:number[]=[]
      for(let i=0;i<rows.length-1;i++){const j=i*2;ids.push(j,j+1,j+2,j+2,j+1,j+3)}
      g.setIndex(ids)
      g.computeVertexNormals()
      put(g,mat)
    }
    const side=profile.slice(1,onion?7:9)
    for(const sign of [-1,1]) {
      strip(side.map(([r,y])=>{
        const inner=radius(Math.min(y,soilTop))
        return [sign*sn*r,y,cs*r,sign*sn*inner,Math.min(y,soilTop),cs*inner]
      }),ceramic)
    }
    strip([0,.08].map(y=>[-sn*radius(y),y,cs*radius(y),sn*radius(y),y,cs*radius(y)]),ceramic)
    const face=(x:number,y:number,z=0)=>new V(x,y,cs*radius(y)+z)
    const soilFace=Array.from({length:16},(_,i)=>{
      const y=.078+(soilTop-.078)*i/15
      return [...face(-radius(y)*sn,y).toArray(),...face(radius(y)*sn,y).toArray()]
    })
    strip(soilFace,earth)
    const mound=new T.Shape()
    const rTop=onion ? .656:.675
    mound.absarc(0,0,rTop,cut-Math.PI/2,1.5*Math.PI-cut,false)
    mound.closePath()
    put(new T.ShapeGeometry(mound,60),earth,new V(0,soilTop,0)).rotation.x=-Math.PI/2
    const grit=[material(0x321c11),material(0x69452b),material(0x58301c),material(0xb28861)]
    for(let i=0;i<210;i++) {
      const r=(rTop-.03)*Math.sqrt(i/210),z=r*Math.sin(i*2.4)
      if(z<rTop*cs)ball(new V(r*Math.cos(i*2.4),soilTop,z),.021+random()*.018,.013+random()*.024,.03,grit[i%11===0?3:i%3])
      const y=.1+random()*(soilTop-.12)
      const d=.003+random()*.008
      ball(face((random()-.5)*1.62*radius(y),y),d,d,.003,grit[i%4])
    }
    const fibre=material(0xe5b978), hair=material(0xbf8f55)
    for(let i=0;i<9;i++){
      const k=i/4-1, depth=(soilTop-.13)*(.92-.49*Math.abs(k)+.09*random())
      const root=(t:number)=>face((onion?k*.17:-.05)+k*(onion ? .16:.36)*Math.pow(t,.7)+.019*Math.sin(8*t+i),soilTop-t*depth,.008)
      branch([0,.13,.32,.53,.72,.9,1].map(root),i===4 ? .011:.006,fibre)
      for(const t of [.25,.56,.77]){
        const a=root(t), dx=(random()-.5)*.19
        branch([a,face(a.x+dx*.6,a.y-.043,.007),face(a.x+dx,a.y-.103,.007)],.003,hair)
      }
    }
    // The twin steel probes enter the soil just behind the lip of the cutaway.
    const shell=material(0xf4e6ce), trim=material(0x232722), steel=material(0xb7bdb9,60)
    const sx=.302, sy=soilTop+.345, sz=.264
    for(const x of [sx-.061,sx+.061]){
      branch([new V(x,sy-.24,sz),new V(x,soilTop,.365),new V(x,.22,.31)],.013,steel)
      for(const y of [.32,.52,.72])put(new T.CylinderGeometry(.017,.017,.026,10),trim,new V(x,y,.31+.055*(y-.22)/(soilTop-.22)))
    }
    put(new RoundedBoxGeometry(.432,.59,.245,5,.112),shell,new V(sx,sy,sz))
    put(new RoundedBoxGeometry(.435,.154,.248,4,.062),trim,new V(sx,sy-.232,sz))
    put(new RoundedBoxGeometry(.275,.02,.16,2,.008),trim,new V(sx,sy+.296,sz))
    for(let i=-2;i<=2;i++)put(new T.BoxGeometry(.004,.002,.14),steel,new V(sx+i*.046,sy+.307,sz))
    ball(new V(sx,sy+.083,sz+.123),.022,.022,.008,trim)
    ball(new V(sx,sy+.083,sz+.129),.017,.017,.007,new T.MeshBasicMaterial({color:0xe4ffe5}))
    put(new T.ConeGeometry(.042,.032,4),trim,new V(sx,sy-.1,sz+.129))
    put(new T.BoxGeometry(.045,.017,.006),trim,new V(sx,sy-.125,sz+.128))
    // Curved blade with a folded midrib, tapered edges and secondary veins.
    const leafMats=[0x4c7022,0x537c24,0x80a035,0x315328,0x467023].map(c=>material(c))
    leafMats.forEach(m=>{m.vertexColors=true})
    const rib=material(0x97a74b)
    function blade(base:T.Vector3,a:number,len:number,slope:number,index:number) {
      const forward = new V(Math.cos(a),0,Math.sin(a))
      const across = new V(-forward.z,0,forward.x)
      const point=(u:number,v:number)=>{
        const width=Math.pow(Math.max(0,Math.sin(Math.PI*u)),.73)*(1.18-.42*u)
        const curl=.91+.13*Math.sin(a*2+index)
        const reach=Math.sin(u*1.44)*.86
        const h=.53*slope*u+.16*Math.sin(Math.PI*u)-curl*u*u*.82+
          width*(.083*v*v+.115*v*Math.sin(u*3+a)+.009*v*v*Math.sin(18*u+a))
        return base.clone().addScaledVector(forward,len*reach)
          .addScaledVector(across,len*(v*width*.32+.065*Math.sin(u*4)))
          .add(new V(0,len*h,0))
      }
      const vertices:number[]=[], faces:number[]=[], colors:number[]=[]
      for(let j=0;j<=16;j++) for(let k=0;k<=8;k++){
        const i=j*9+k
        vertices.push(...point(j/16,k/4-1).toArray())
        const tone=.72+.3*j/16+.1*Math.abs(k-4)/4+random()*.14
        colors.push(tone, tone, .88*tone)
        if(j<16&&k<8)faces.push(i,i+1,i+9,i+9,i+1,i+10)
      }
      const g=new T.BufferGeometry()
      g.setAttribute('position',new T.Float32BufferAttribute(vertices,3))
      g.setAttribute('color',new T.Float32BufferAttribute(colors,3))
      g.setIndex(faces)
      g.computeVertexNormals()
      put(g,leafMats[index%5])
      branch([point(0,0),point(.32,0),point(.6,0),point(.94,0)],.004,rib)
      if(len>.6) for(const t of [.21,.39,.56]) for(const side of [-1,1])
        branch([point(t,0),point(t+.09,side*.45),point(t+.22,side*.87)],.002,rib)
    }
    const growth=Math.min(1,Math.max(0,day)/40)
    if(onion){
      const bulb=material(0x9c3d54)
      const greens=[0x537325,0x7b9634,0x466225,0x68883e].map(c=>material(c))
      for(let i=0;i<6;i++){
        const a=i*tau/6+.36
        const p=new V(.32*Math.cos(a)-.065,soilTop+.05,.23*Math.sin(a)-.088)
        ball(p,.131,.11+.08*growth,.127,bulb)
        for(let j=0;j<5;j++){
          const b=a+j*2.4
          const height=(.38+growth*1.77)*(.65+.46*random())*(day>55 ? .82:1)
          const base=p.clone().add(new V(.055*Math.cos(b),.04,.055*Math.sin(b)))
          const path=[0,.23,.55,.81,1].map(t=>base.clone().add(new V(
            Math.cos(b)*(.12*t+.27*t*t)+Math.cos(a)*.32*t*t, height*t,
            Math.sin(b)*.38*t+.14*Math.sin(a)*t*t)))
          const tube=new T.TubeGeometry(new T.CatmullRomCurve3(path),14,.044,8)
          const pos=tube.attributes.position
          for(let k=0;k<pos.count;k++){
            const t=Math.floor(k/9)/14
            const pt=new V().fromBufferAttribute(pos,k).lerp(tube.parameters.path.getPointAt(t),.92*Math.pow(t,1.4))
            pos.setXYZ(k,pt.x,pt.y,pt.z)
          }
          tube.computeVertexNormals()
          put(tube,greens[(i+j)%4])
        }
      }
    }else{
      const height=.51+growth*2.12
      const trunk=(t:number)=>new V(-.06+.068*Math.sin(t*7),soilTop+height*t,.043*Math.sin(t*9))
      branch([0,.24,.48,.75,1].map(trunk),.027)
      const red=material(0xc93116,32), pollen=material(0xe89c1e)
      const count=4+Math.round(16*growth)
      for(let i=0;i<count;i++){
        const t=.32+.68*i/count, a=i*2.4+.75
        const p=trunk(t)
        const size=(.38+.68*growth)*(1-.32*t)
        const end=p.clone().add(new V(Math.cos(a)*.64,.34,Math.sin(a)*.64).multiplyScalar(size))
        branch([p,p.clone().lerp(end,.5).add(new V(0,.03,0)),end],.013)
        if(t<.6 && Math.sin(a)>.18 && Math.cos(a)>.1)continue
        blade(end,a,size,.18+t*.92,i)
        if(growth>.3)blade(end,a+1.12,size*.87,.42+t*.83,i+2)
        if(growth>.62 && i%2===1)blade(end,a-.95,size*.75,.35+t*.95,i+1)
        if(day<31 || (day>=56 ? i%2 : i%3===1) || i<2)continue
        const bud=end.clone().add(new V(Math.cos(a)*.4,day>=56?-.12:.26,Math.sin(a)*.4))
        branch([end,end.clone().lerp(bud,.5).add(new V(0,.07,0)),bud],.009)
        if(day>=56){
          const path=[0,.23,.5,.8,1].map(t=>bud.clone().add(new V(.1*t*t,-t*.49,.08*Math.sin(t*4))))
          const pepper=new T.TubeGeometry(new T.CatmullRomCurve3(path),18,.074,10)
          const pos=pepper.attributes.position
          for(let k=0;k<pos.count;k++){
            const t=Math.floor(k/11)/18
            const pt=new V().fromBufferAttribute(pos,k).lerp(pepper.parameters.path.getPointAt(t),t*t)
            pos.setXYZ(k,pt.x,pt.y,pt.z)
          }
          pepper.computeVertexNormals()
          put(pepper,red)
          ball(bud,.078,.038,.078,stem)
        }else{
          const normal=new V(Math.cos(a),.35,Math.sin(a)).normalize()
          for(let j=0;j<5;j++){
            const v=j*tau/5+.23*i
            const dir=new V(-Math.sin(a),0,Math.cos(a)).applyAxisAngle(normal,v)
            const petal=ball(bud.clone().addScaledVector(dir,.096),.071,.122,.028,ivory)
            petal.quaternion.setFromRotationMatrix(new T.Matrix4().makeBasis(new V().crossVectors(dir,normal),dir,normal))
          }
          ball(bud.clone().addScaledVector(normal,.038),.04,.04,.04,pollen)
          for(let j=0;j<6;j++){
            const dir=new V(-Math.sin(a),0,Math.cos(a)).applyAxisAngle(normal,j*tau/6)
            ball(bud.clone().addScaledVector(normal,.071).addScaledVector(dir,.031),.013,.018,.013,pollen)
          }
        }
      }
      blade(trunk(1),1.8,.35+.25*growth,1.45,2)
    }
    // Only the parent rotates. Batch static petals, veins and soil by material.
    const batches=new Map<T.Material,T.Mesh[]>()
    for(const child of plant.children){
      if(!(child instanceof T.Mesh))continue
      const group=batches.get(child.material) ?? []
      group.push(child)
      batches.set(child.material,group)
    }
    for(const [mat,meshes] of batches){
      if(meshes.length<2)continue
      const parts=meshes.map(m=>{
        m.updateMatrix()
        return m.geometry.clone().applyMatrix4(m.matrix)
      })
      const merged=mergeGeometries(parts)
      parts.forEach(g=>g.dispose())
      if(!merged)continue
      for(const m of meshes){
        plant.remove(m)
        m.geometry.dispose()
      }
      put(merged,mat)
    }
    return {plant,earth,top:new T.Box3().setFromObject(plant).max.y}
  }

  function release(group:T.Group){
    const resources=new Set<T.BufferGeometry|T.Material|T.Texture>()
    group.traverse(obj=>{
      if(!(obj instanceof T.Mesh))return
      resources.add(obj.geometry)
      resources.add(obj.material)
      if(obj.material.map)resources.add(obj.material.map)
    })
    resources.forEach(r=>r.dispose())
  }
  let current:ReturnType<typeof buildPlant> | undefined
  let modelKey=''
  let presented=false
  const cache=new Map<string,ReturnType<typeof buildPlant>>()
  let top=0
  let angle=0, zoom=1
  const draw=()=>{
    const w=canvas.clientWidth,h=canvas.clientHeight
    if(!current || !w || !h || gl.isContextLost())return
    const ratio=renderer.getPixelRatio()
    if(buffer.width!==Math.floor(w*ratio) || buffer.height!==Math.floor(h*ratio)){
      renderer.setSize(w,h,false)
    }
    const half=Math.max(3.85,top+.4,3.25*h/w)/(2*zoom)
    camera.left=-half*w/h;camera.right=-camera.left
    camera.top=half;camera.bottom=-half
    camera.position.set(0,half+1.9,9)
    camera.lookAt(0,half-.21,0)
    camera.updateProjectionMatrix()
    plant.rotation.y=angle
    renderer.render(scene,camera)
    if(gl.isContextLost())return
    if(canvas.width!==buffer.width)canvas.width=buffer.width
    if(canvas.height!==buffer.height)canvas.height=buffer.height
    output.globalCompositeOperation='copy'
    output.drawImage(buffer,0,0)
    if(!presented){
      presented=true
      onFrame()
    }
  }
  const observer=new ResizeObserver(draw)
  observer.observe(canvas)
  buffer.addEventListener('webglcontextlost',onLost)
  return {
    update(species:number,day:number,dryness:number){
      const nextKey=species+'-'+day
      // Build off-scene and swap before the next paint. Sensor changes only affect soil.
      if(!current || modelKey!==nextKey){
        const next=cache.get(nextKey) ?? buildPlant(species,day)
        cache.delete(nextKey)
        cache.set(nextKey,next)
        scene.remove(plant)
        current=next
        plant=next.plant
        top=next.top
        scene.add(plant)
        modelKey=nextKey
        // Keep a bounded set for back-and-forth pot selection.
        if(cache.size>4){
          const oldest=cache.keys().next().value!
          release(cache.get(oldest)!.plant)
          cache.delete(oldest)
        }
      }
      current.earth.color.setHex(0x8b6246).lerp(new T.Color(0xcb9964),dryness)
      draw()
    },
    view(yaw:number,scale:number){angle=yaw;zoom=scale;draw()},
    dispose(){
      observer.disconnect()
      buffer.removeEventListener('webglcontextlost',onLost)
      cache.forEach(item=>release(item.plant))
      cache.clear()
      sun.shadow.dispose()
      renderer.dispose()
      renderer.forceContextLoss()
    }
  }
}
