import type { Observable } from 'rxjs';
import type { operations } from '../out-tsc/openapi/types';
import type { ArticlesApi } from '../src/app/pages/articles/articles.api';
import type { FeedApi } from '../src/app/pages/feed/feed.api';
import type { ProfileApi } from '../src/app/pages/profile/profile.api';
import type { RegistrationApi } from '../src/app/pages/register/registration.api';
import type { TopicsApi } from '../src/app/pages/topics/topics.api';
import type { CsrfApi } from '../src/app/session/csrf.api';
import type { SessionStore } from '../src/app/session/session.store';

type Session = InstanceType<typeof SessionStore>;
type Json<T extends { content: { 'application/json': unknown } }> = T['content']['application/json'];
type Empty<T extends { content?: never }> = void;
type Emits<F extends (...args: never[]) => Observable<unknown>> =
  ReturnType<F> extends Observable<infer T> ? T : never;
type Accepts<Expected, Actual extends Expected> = Actual;

// Angular must be able to read each successful response the contract permits.
export type Responses = [
  Accepts<Emits<CsrfApi['headers']>[string], Json<operations['getCsrfToken']['responses'][200]>['token']>,
  Accepts<Emits<RegistrationApi['create']>, Json<operations['registerAccount']['responses'][201]>>,
  Accepts<Emits<Session['login']>, Empty<operations['createSession']['responses'][204]>>,
  Accepts<Emits<Session['logout']>, Empty<operations['deleteSession']['responses'][204]>>,
  Accepts<Emits<ProfileApi['current']>, Json<operations['getCurrentProfile']['responses'][200]>>,
  Accepts<Emits<ProfileApi['update']>, Json<operations['updateCurrentProfile']['responses'][200]>>,
  Accepts<Emits<FeedApi['list']>, Json<operations['getFeed']['responses'][200]>>,
  Accepts<Emits<TopicsApi['list']>, Json<operations['listTopics']['responses'][200]>>,
  Accepts<Emits<TopicsApi['setSubscription']>, Empty<operations['subscribeToTopic']['responses'][204]>>,
  Accepts<Emits<TopicsApi['setSubscription']>, Empty<operations['unsubscribeFromTopic']['responses'][204]>>,
  Accepts<Emits<ArticlesApi['publish']>, Json<operations['publishArticle']['responses'][201]>>,
  Accepts<Emits<ArticlesApi['detail']>, Json<operations['getArticle']['responses'][200]>>,
  Accepts<Emits<ArticlesApi['comment']>, Json<operations['createArticleComment']['responses'][201]>>
];

// Each of these operations declares a closed JSON request object.
interface ClientBodies {
  registerAccount: Parameters<RegistrationApi['create']>[0];
  createSession: Parameters<Session['login']>[0];
  updateCurrentProfile: Parameters<ProfileApi['update']>[0];
  publishArticle: Parameters<ArticlesApi['publish']>[0];
  createArticleComment: { body: Parameters<ArticlesApi['comment']>[1] };
}
type ContractBodies = { [K in keyof ClientBodies]: Json<operations[K]['requestBody']> };
export type Requests = Accepts<ContractBodies, ClientBodies>;
type ExtraFields = { [K in keyof ClientBodies]: Exclude<keyof ClientBodies[K], keyof ContractBodies[K]> };
export type UndeclaredRequestFields = Accepts<never, ExtraFields[keyof ClientBodies]>;
