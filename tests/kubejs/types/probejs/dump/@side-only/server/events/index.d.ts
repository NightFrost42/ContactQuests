import { $QuestBatchJS, $MailReceivedEventJS, $QuestStateEventJS, $ContactKubeJSPlugin$RegisterReplacersEvent } from "@package/com/creeperyang/contactquests/compat/kubejs";

declare module "@side-only/server/events" {
}

export {};

declare global {
    namespace ContactEvents {
        function mutexChanged(handler: ((event: $QuestStateEventJS) => void)): void;
        function registerReplacers(handler: ((event: $ContactKubeJSPlugin$RegisterReplacersEvent) => void)): void;
        function quests(handler: ((event: $QuestBatchJS) => void)): void;
        function mailReceived(handler: ((event: $MailReceivedEventJS) => void)): void;
        function tagUnlocked(handler: ((event: $QuestStateEventJS) => void)): void;
        function scriptBlockChanged(handler: ((event: $QuestStateEventJS) => void)): void;
    }
}
