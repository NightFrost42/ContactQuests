import { $ContactKubeJSPlugin } from "@package/com/creeperyang/contactquests/compat/kubejs";

declare module "@side-only/server/bindings" {
}

export {};

declare global {
    let ContactQuests: $ContactKubeJSPlugin;
}
