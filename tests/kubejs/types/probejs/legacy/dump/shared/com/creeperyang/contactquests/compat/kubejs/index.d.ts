export {} // mark the file as module
declare module "java:com/creeperyang/contactquests/compat/kubejs" {
    export class $QuestStateEventJS {
        "getKind"(): string

        get "kind"(): string
    }
    export type $QuestStateEventJS_ = $QuestStateEventJS;
    export class $QuestBatchJS {
        "chapter"(string0: string): string
        "chapter"(string0: string, object1: any): string
        "quest"(string0: string, string1: string, object2: any): string
        "quest"(string0: string, string1: string): string
        "remove"(string0: string): boolean
        "template"(string0: string, object1: any): any
    }
    export type $QuestBatchJS_ = $QuestBatchJS;
    export class $MailReceivedEventJS {
        readonly "isPostcard": any;

        "getItems"(): any
        "intercept"(): void

        get "items"(): any
    }
    export type $MailReceivedEventJS_ = $MailReceivedEventJS;
    export class $ContactKubeJSPlugin {
        static readonly "INSTANCE": $ContactKubeJSPlugin;

        static "batch"(minecraftServer0: any, consumer1: any): any
        static "createChapter"(serverLevel0: any, string1: string, object2: any): any
    }
    export type $ContactKubeJSPlugin_ = $ContactKubeJSPlugin;
    export class $ContactKubeJSPlugin$RegisterReplacersEvent {
        constructor();

        "registerNpcReply"(biFunction0: any): void
        "registerPostcardTask"(string0: string, biFunction1: any): void
    }
    export type $ContactKubeJSPlugin$RegisterReplacersEvent_ = $ContactKubeJSPlugin$RegisterReplacersEvent;
}
