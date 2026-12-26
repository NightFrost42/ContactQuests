declare module "packages/com/creeperyang/contactquests/compat/kubejs/$QuestStateEventJS" {

export class $QuestStateEventJS {
"getKind"(): string
get "kind"(): string
}
export type $QuestStateEventJS$Type = ($QuestStateEventJS);
declare global {
export type $QuestStateEventJS_ = $QuestStateEventJS$Type;
}}
declare module "packages/com/creeperyang/contactquests/compat/kubejs/$QuestBatchJS" {

export class $QuestBatchJS {
"chapter"(arg0: string, arg1: any): string
"chapter"(arg0: string): string
"quest"(arg0: string, arg1: string, arg2: any): string
"quest"(arg0: string, arg1: string): string
"remove"(arg0: string): boolean
"template"(arg0: string, arg1: any): any
}
export type $QuestBatchJS$Type = ($QuestBatchJS);
declare global {
export type $QuestBatchJS_ = $QuestBatchJS$Type;
}}
declare module "packages/com/creeperyang/contactquests/compat/kubejs/$MailReceivedEventJS" {

export class $MailReceivedEventJS {
readonly "isPostcard": any
"getItems"(): any
"intercept"(): void
get "items"(): any
}
export type $MailReceivedEventJS$Type = ($MailReceivedEventJS);
declare global {
export type $MailReceivedEventJS_ = $MailReceivedEventJS$Type;
}}
declare module "packages/com/creeperyang/contactquests/compat/kubejs/$ContactKubeJSPlugin" {

export class $ContactKubeJSPlugin {
static readonly "INSTANCE": $ContactKubeJSPlugin
static "batch"(arg0: any, arg1: any): any
static "createChapter"(arg0: any, arg1: string, arg2: any): any
}
export type $ContactKubeJSPlugin$Type = ($ContactKubeJSPlugin);
declare global {
export type $ContactKubeJSPlugin_ = $ContactKubeJSPlugin$Type;
}}
declare module "packages/com/creeperyang/contactquests/compat/kubejs/$ContactKubeJSPlugin$RegisterReplacersEvent" {

export class $ContactKubeJSPlugin$RegisterReplacersEvent {
constructor()
"registerNpcReply"(arg0: any): void
"registerPostcardTask"(arg0: string, arg1: any): void
}
export type $ContactKubeJSPlugin$RegisterReplacersEvent$Type = ($ContactKubeJSPlugin$RegisterReplacersEvent);
declare global {
export type $ContactKubeJSPlugin$RegisterReplacersEvent_ = $ContactKubeJSPlugin$RegisterReplacersEvent$Type;
}}
