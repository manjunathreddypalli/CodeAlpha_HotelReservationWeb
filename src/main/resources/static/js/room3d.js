import * as THREE from '/vendor/three/three.module.min.js';
import { OrbitControls } from '/vendor/three/OrbitControls.js';
import { GLTFLoader } from '/vendor/three/GLTFLoader.js';

const MODEL_META = {
    "Standard Room": {
        url: "/models/standard-room.glb",
        title: "Standard Room (3D Architectural Tour)",
        highlights: [
            "King-size bed with warm bedside lamps",
            "Wall-mounted Television & console",
            "Dedicated work desk & ergonomic chair",
            "Attached tiled bathroom with walk-in shower",
            "Modern oak-and-navy interior"
        ],
        cameraPos: [5.4, 4.2, 5.6],
        target: [0, 0.7, 0]
    },
    "Deluxe Room": {
        url: "/models/deluxe-room.glb",
        title: "Deluxe Room (3D Architectural Tour)",
        highlights: [
            "Premium king-size bed with tufted headboard",
            "Plush lounge sofa, coffee table & smart TV",
            "Private glass-railed outdoor balcony",
            "Spacious walnut-and-teal interior",
            "Premium marble double-vanity bathroom"
        ],
        cameraPos: [6.4, 4.8, 6.4],
        target: [-0.3, 0.8, 0]
    },
    "Executive Suite": {
        url: "/models/executive-suite.glb",
        title: "Executive Suite (3D Architectural Tour)",
        highlights: [
            "Separate private bedroom with upholstered bench",
            "Expansive living room with L-sofa & dining area",
            "Panoramic large windows across the back facade",
            "Premium furniture & 65-inch Smart TV",
            "Luxury marble bathroom with jacuzzi & rain shower"
        ],
        cameraPos: [7.8, 5.6, 7.2],
        target: [0.2, 0.8, 0]
    }
};

class Room3DViewer {
    constructor(containerId) {
        this.container = document.getElementById(containerId);
        this.scene = null;
        this.camera = null;
        this.renderer = null;
        this.controls = null;
        this.loader = new GLTFLoader();
        this.currentModel = null;
        this.initialized = false;
        this.autoRotate = true;
        this.activeCategory = "Standard Room";
    }

    init() {
        if (this.initialized || !this.container) return;
        this.initialized = true;

        const width = this.container.clientWidth || 720;
        const height = this.container.clientHeight || 460;

        this.scene = new THREE.Scene();
        this.scene.background = new THREE.Color(0xe2e8f0);

        this.camera = new THREE.PerspectiveCamera(45, width / height, 0.1, 100);
        this.camera.position.set(5.6, 4.4, 5.8);

        this.renderer = new THREE.WebGLRenderer({ antialias: true });
        this.renderer.setSize(width, height);
        this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
        this.renderer.shadowMap.enabled = true;
        this.renderer.outputColorSpace = THREE.SRGBColorSpace;
        this.container.innerHTML = "";
        this.container.appendChild(this.renderer.domElement);

        this.controls = new OrbitControls(this.camera, this.renderer.domElement);
        this.controls.enableDamping = true;
        this.controls.dampingFactor = 0.06;
        this.controls.minDistance = 3.0;
        this.controls.maxDistance = 16.0;
        this.controls.maxPolarAngle = Math.PI / 2 - 0.04;
        this.controls.autoRotate = this.autoRotate;
        this.controls.autoRotateSpeed = 0.9;

        // Architectural lighting
        const hemi = new THREE.HemisphereLight(0xffffff, 0x64748b, 1.15);
        this.scene.add(hemi);

        const keyLight = new THREE.DirectionalLight(0xfffbeb, 1.35);
        keyLight.position.set(6, 10, 7);
        keyLight.castShadow = true;
        this.scene.add(keyLight);

        const fillLight = new THREE.DirectionalLight(0xe0f2fe, 0.55);
        fillLight.position.set(-7, 5, -5);
        this.scene.add(fillLight);

        const grid = new THREE.GridHelper(14, 28, 0x94a3b8, 0xcbd5e1);
        grid.position.y = -0.01;
        this.scene.add(grid);

        window.addEventListener("resize", () => this.resize());
        this.animate();
        this.loadCategory(this.activeCategory);
    }

    resize() {
        if (!this.initialized || !this.container) return;
        const width = this.container.clientWidth;
        const height = this.container.clientHeight;
        if (width <= 0 || height <= 0) return;
        this.camera.aspect = width / height;
        this.camera.updateProjectionMatrix();
        this.renderer.setSize(width, height);
    }

    animate() {
        requestAnimationFrame(() => this.animate());
        if (this.controls) {
            this.controls.autoRotate = this.autoRotate;
            this.controls.update();
        }
        if (this.renderer && this.scene && this.camera) {
            this.renderer.render(this.scene, this.camera);
        }
    }

    loadCategory(category) {
        this.activeCategory = MODEL_META[category] ? category : "Standard Room";
        if (!this.initialized) {
            this.init();
            return;
        }

        const meta = MODEL_META[this.activeCategory];
        const statusEl = document.getElementById("viewer-3d-status");
        if (statusEl) statusEl.textContent = `Loading ${this.activeCategory} 3D model...`;

        if (this.currentModel) {
            this.scene.remove(this.currentModel);
            this.currentModel = null;
        }

        this.loader.load(
            meta.url,
            (gltf) => {
                this.currentModel = gltf.scene;
                this.currentModel.traverse((child) => {
                    if (child.isMesh) {
                        child.castShadow = true;
                        child.receiveShadow = true;
                    }
                });
                this.scene.add(this.currentModel);
                this.resetCamera();
                if (statusEl) {
                    statusEl.textContent = "Interactive GLB loaded — Drag to rotate, scroll to zoom, right-drag to pan.";
                }
            },
            undefined,
            (err) => {
                if (statusEl) {
                    statusEl.textContent = `Could not load 3D GLB model (${err.message || "error"}).`;
                }
            }
        );

        return meta;
    }

    resetCamera() {
        const meta = MODEL_META[this.activeCategory] || MODEL_META["Standard Room"];
        if (!this.camera || !this.controls) return;
        this.camera.position.set(...meta.cameraPos);
        this.controls.target.set(...meta.target);
        this.controls.update();
    }

    zoom(factor) {
        if (!this.camera || !this.controls) return;
        const dir = new THREE.Vector3().subVectors(this.camera.position, this.controls.target);
        dir.multiplyScalar(factor);
        const len = dir.length();
        if (len >= this.controls.minDistance && len <= this.controls.maxDistance) {
            this.camera.position.copy(this.controls.target).add(dir);
            this.controls.update();
        }
    }

    toggleAutoRotate() {
        this.autoRotate = !this.autoRotate;
        return this.autoRotate;
    }

    getMeta(category) {
        return MODEL_META[category] || MODEL_META["Standard Room"];
    }
}

window.Room3DViewer = new Room3DViewer("three-canvas-host");
