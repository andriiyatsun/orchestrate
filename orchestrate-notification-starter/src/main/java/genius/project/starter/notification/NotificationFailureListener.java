package genius.project.starter.notification;

@FunctionalInterface
public interface NotificationFailureListener {

    void onFailure(Notification notification, Exception cause);
}
