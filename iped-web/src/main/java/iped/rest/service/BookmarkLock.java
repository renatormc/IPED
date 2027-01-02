package iped.rest.service;

import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

import org.glassfish.jersey.server.monitoring.ApplicationEvent;
import org.glassfish.jersey.server.monitoring.ApplicationEventListener;
import org.glassfish.jersey.server.monitoring.RequestEvent;
import org.glassfish.jersey.server.monitoring.RequestEventListener;

import iped.engine.webapi.Bookmarks;
import iped.engine.webapi.Selection;

/**
 * One change of bookmarks and check boxes at a time: the multi-case bookmarks of
 * the engine are not synchronized. As a Jersey listener, it holds {@link #LOCK}
 * while the methods of the original web API that write them run; other writers
 * take the lock themselves.
 */
public class BookmarkLock implements ApplicationEventListener {

    public static final ReentrantLock LOCK = new ReentrantLock();

    private static final Set<Class<?>> RESOURCES = Set.of(Bookmarks.class, Selection.class);

    @Override
    public void onEvent(ApplicationEvent event) {
        // only requests matter
    }

    @Override
    public RequestEventListener onRequest(RequestEvent request) {
        return "GET".equals(request.getContainerRequest().getMethod()) ? null : new Listener();
    }

    private static class Listener implements RequestEventListener {
        private boolean held;

        @Override
        public void onEvent(RequestEvent event) {
            switch (event.getType()) {
                case RESOURCE_METHOD_START:
                    if (RESOURCES.contains(event.getUriInfo().getMatchedResourceMethod().getInvocable().getHandler()
                            .getHandlerClass())) {
                        LOCK.lock();
                        held = true;
                    }
                    break;
                case RESOURCE_METHOD_FINISHED:
                case FINISHED:
                    if (held) {
                        held = false;
                        LOCK.unlock();
                    }
                    break;
                default:
            }
        }
    }
}
