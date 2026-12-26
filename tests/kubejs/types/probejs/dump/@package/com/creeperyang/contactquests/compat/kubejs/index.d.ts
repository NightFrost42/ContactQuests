import { $Object } from "@package/java/lang";

declare module "@package/com/creeperyang/contactquests/compat/kubejs" {
    export class $ContactKubeJSPlugin$RegisterReplacersEvent {
        registerPostcardTask(arg0: string, arg1: $Object): void;
        registerNpcReply(arg0: $Object): void;
        constructor();
    }
    export class $QuestStateEventJS {
        getKind(): string;
        get kind(): string;
    }
    export class $MailReceivedEventJS {
        intercept(): void;
        getItems(): $Object;
        isPostcard: $Object;
        get items(): $Object;
    }
    export class $QuestBatchJS {
        chapter(arg0: string, arg1: $Object): string;
        chapter(arg0: string): string;
        quest(arg0: string, arg1: string, arg2: $Object): string;
        quest(arg0: string, arg1: string): string;
        remove(arg0: string): boolean;
        template(arg0: string, arg1: $Object): $Object;
    }
    export class $ContactKubeJSPlugin {
        static createChapter(arg0: $Object, arg1: string, arg2: $Object): $Object;
        static batch(arg0: $Object, arg1: $Object): $Object;
    }
}

export {};
