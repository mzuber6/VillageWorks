package io.github.mzuber.villageworks.employment;

public final class RoadworkerRole extends AbstractWorkerRole {
    public static final RoadworkerRole INSTANCE=new RoadworkerRole();
    private RoadworkerRole(){}
    public String id(){return "roadworker";}
    public String label(){return "Roadworker";}
    public boolean supports(String projectType){return "road".equals(projectType);}
}
