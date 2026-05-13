package software.sunnyday.oci.task;

record OciCustomView(String id, String label) {
    @Override
    public String toString() {
        return label == null || label.isBlank() ? id : label;
    }
}
