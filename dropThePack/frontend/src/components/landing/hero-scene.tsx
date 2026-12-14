"use client";

import { ContactShadows, Float, RoundedBox, Sparkles } from "@react-three/drei";
import { Canvas, useFrame } from "@react-three/fiber";
import { useRef } from "react";
import type { Group, Mesh } from "three";

function Parcel() {
  const group = useRef<Group>(null);
  useFrame((state, delta) => {
    const g = group.current;
    if (!g) return;
    // follow the pointer a little, and keep a slow spin
    g.rotation.y += delta * 0.35;
    g.rotation.x += (state.pointer.y * 0.35 - g.rotation.x) * 0.05;
    g.position.x += (state.pointer.x * 0.25 - g.position.x) * 0.05;
  });
  return (
    <group ref={group}>
      <RoundedBox args={[2, 1.5, 1.6]} radius={0.08} smoothness={6} castShadow>
        <meshStandardMaterial color="#e9a54b" roughness={0.75} metalness={0.02} />
      </RoundedBox>
      {/* tape */}
      <mesh position={[0, 0.752, 0]}>
        <boxGeometry args={[2.02, 0.01, 0.34]} />
        <meshStandardMaterial color="#f8d79a" roughness={0.4} />
      </mesh>
      <mesh position={[0, 0.1, 0.805]}>
        <boxGeometry args={[0.34, 1.32, 0.01]} />
        <meshStandardMaterial color="#f8d79a" roughness={0.4} />
      </mesh>
      {/* shipping label */}
      <mesh position={[-0.55, -0.35, 0.806]}>
        <boxGeometry args={[0.6, 0.38, 0.01]} />
        <meshStandardMaterial color="#ffffff" roughness={0.6} />
      </mesh>
      <mesh position={[-0.55, -0.3, 0.812]}>
        <boxGeometry args={[0.44, 0.05, 0.005]} />
        <meshStandardMaterial color="#10b981" />
      </mesh>
      <mesh position={[-0.6, -0.42, 0.812]}>
        <boxGeometry args={[0.34, 0.04, 0.005]} />
        <meshStandardMaterial color="#94a3b8" />
      </mesh>
    </group>
  );
}

/** Relay nodes orbiting the parcel: each one is a partner who carries it part of the way. */
function Orbit({ radius, speed, color, tilt, count }: { radius: number; speed: number; color: string; tilt: number; count: number }) {
  const group = useRef<Group>(null);
  useFrame((_, delta) => {
    if (group.current) group.current.rotation.y += delta * speed;
  });
  return (
    <group rotation={[tilt, 0, tilt / 2]}>
      <mesh rotation={[Math.PI / 2, 0, 0]}>
        <torusGeometry args={[radius, 0.008, 8, 160]} />
        <meshBasicMaterial color={color} transparent opacity={0.35} />
      </mesh>
      <group ref={group}>
        {Array.from({ length: count }, (_, i) => {
          const a = (i / count) * Math.PI * 2;
          return <Node key={i} position={[Math.cos(a) * radius, 0, Math.sin(a) * radius]} color={color} />;
        })}
      </group>
    </group>
  );
}

function Node({ position, color }: { position: [number, number, number]; color: string }) {
  const ref = useRef<Mesh>(null);
  useFrame((state) => {
    if (ref.current) ref.current.scale.setScalar(1 + Math.sin(state.clock.elapsedTime * 3 + position[0]) * 0.15);
  });
  return (
    <mesh ref={ref} position={position}>
      <sphereGeometry args={[0.09, 24, 24]} />
      <meshStandardMaterial color={color} emissive={color} emissiveIntensity={1.6} />
    </mesh>
  );
}

export default function HeroScene() {
  return (
    <Canvas camera={{ position: [0, 1.2, 6], fov: 42 }} dpr={[1, 2]} shadows gl={{ antialias: true, alpha: true }}>
      <ambientLight intensity={0.55} />
      <directionalLight position={[4, 6, 5]} intensity={2.2} castShadow />
      <pointLight position={[-4, 2, -2]} intensity={30} color="#22d3ee" />
      <pointLight position={[3, -1, 3]} intensity={18} color="#10b981" />
      <Float speed={2} rotationIntensity={0.4} floatIntensity={1.2}>
        <Parcel />
      </Float>
      <Orbit radius={2.4} speed={0.5} color="#10b981" tilt={0.35} count={4} />
      <Orbit radius={3.1} speed={-0.32} color="#22d3ee" tilt={-0.5} count={3} />
      <Orbit radius={3.7} speed={0.22} color="#a78bfa" tilt={0.9} count={2} />
      <Sparkles count={60} scale={[9, 5, 5]} size={2.4} speed={0.4} color="#a7f3d4" />
      <ContactShadows position={[0, -1.9, 0]} opacity={0.35} scale={10} blur={2.6} far={4} />
    </Canvas>
  );
}
