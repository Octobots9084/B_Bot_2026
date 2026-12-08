package frc.robot.Subsystems.Vision;

import org.photonvision.EstimatedRobotPose;
// Represents a PhotonVision camera
import org.photonvision.PhotonCamera;
//i lowkey forgot why this is here
import java.nio.file.DirectoryStream.Filter;
//holds data types, more specific then list
import java.util.ArrayList;
//holds data types, needed for unread results
import java.util.List;
import java.util.Optional;

import javax.lang.model.util.ElementScanner14;

//Contains all vision detections from a single camera frame
import org.photonvision.targeting.PhotonPipelineResult;
// Represents one detected target (AprilTag, reflective tape, etc.)
import org.photonvision.targeting.PhotonTrackedTarget;
import com.ctre.phoenix6.Utils;
import edu.wpi.first.math.Matrix;
import edu.wpi.first.math.geometry.Pose2d;
import edu.wpi.first.math.numbers.N1;
import edu.wpi.first.math.numbers.N3;
//timer that starts when the match starts
import edu.wpi.first.wpilibj.Timer;
// Calculates robot position on the field using detected AprilTags
import org.photonvision.PhotonPoseEstimator;
import org.photonvision.PhotonUtils;

//the constants we made
import frc.robot.Constants;



public class VisionIOSystem implements VisionIO{

    /*
    uses the FilteredCameraResults class
    FilteredCameraResults objects contains all the information from one camera
    including type(multitag, singletag)(enum), PhotonTrackedTargets, and EstimatedRobotPose 
    */

    private final PhotonCamera[] cameras;
    private final PhotonPoseEstimator[] photonEstimators;
    public double lastMultitag = -1;
    //all the filteredResults from every camera from every unread reading
    public ArrayList<FilteredCameraResults> filteredResults = new ArrayList<>();
    //an arraylist of all of the unread results from each camera is created 
    public ArrayList<List<PhotonPipelineResult>> cameraResults = new ArrayList<>();

    public List<PhotonPipelineResult> unreadResults = new ArrayList<>();
    private EstimateConsumer estConsumer;
    public static VisionIOSystem instance;

    //constructor for cameras and pose estimator
    public VisionIOSystem(EstimateConsumer estConsumer){
    this.estConsumer = estConsumer;
    cameras = new PhotonCamera[] {
            new PhotonCamera("Left-Camera"), 
            new PhotonCamera("Right-Camera"),
            new PhotonCamera("Front-Camera")
    };
    instance = this;
    //need the real values in constants
    photonEstimators = new PhotonPoseEstimator[] {
            
            new PhotonPoseEstimator(Constants.kTagLayout, Constants.robotToCamLeft),
            new PhotonPoseEstimator(Constants.kTagLayout, Constants.robotToCamRight),  
            new PhotonPoseEstimator(Constants.kTagLayout, Constants.shooterCam)
    };

    }

    public static VisionIOSystem getInstance(){
        return instance;
    }

    public static void setInstance(VisionIOSystem newInstance){
        instance = newInstance;
    }

    public void periodic(){
        //previous arraylists get emptied
        cameraResults.clear();
        filteredResults.clear();
        unreadResults.clear();    


        //all the unread results for each camera get added to a list
        for(int h= 0; h < cameras.length; h++){
            unreadResults = cameras[h].getAllUnreadResults();
            cameraResults.add(unreadResults);
        }

        
        //fill FilteredResults with FilteredCameraResultsObjects
        filterResults(cameraResults, photonEstimators);

        chooseResults();
       
        estimateStandardDeviation();

        //send the FilteredCameraResults arraylist to the pose esimator
        sendResults();

        //log numTags, if the cameras were connected, and the confidence
    }
        // takes a camera returns true if connected
        public boolean cameraConnected(int cameraNum){
            return cameras[cameraNum].isConnected();
        }

        //returns true if all of the cameras are connected
        public boolean camerasConnected(PhotonCamera[] cameras){
            for(int i = 0; i < 3; i++){
                if(!cameras[i].isConnected()){
                    return false;
                }
            }
            return true;
        }

    //turns results into filtered results objects
    public void filterResults(ArrayList<List<PhotonPipelineResult>> results, PhotonPoseEstimator[] photonEstimator){
        for(int c =0; c < results.size(); c++){
            for(int i = 0; i < results.get(c).size(); i++){
                PhotonPipelineResult result = results.get(c).get(i);
                FilteredCameraResults filteredResult = new FilteredCameraResults(result, photonEstimator[c]);
                filteredResults.add(filteredResult);
            }
        }
    }

    //keeps all multitag targets and removes single tag targets unless we dont have a multitag target from within .1
    public void chooseResults(){
        for(int i =0; i< filteredResults.size(); i++){
            FilteredCameraResults result = filteredResults.get(i);
            if(result.getNumTargets() == 0){
                filteredResults.remove(i);
                i--;
            }else if(result.getNumTargets() == 1){
                //there hasn't been a multitag in .1 seconds
                if(Timer.getFPGATimestamp() -0.1 > lastMultitag && 
                //this result comes after the last multitag
                result.getTimeStamp() > lastMultitag &&
                //this result has low ambiguity
                result.getResult().getTargets().get(0).poseAmbiguity < .2){
                    //we can do singletag
                }else{
                    filteredResults.remove(i);
                    i--;
                }
            }else{
                if(result.getTimeStamp() > lastMultitag){
                    lastMultitag = result.getTimeStamp();
                }
            }
        }
    }

    //estimate standard deviation
    //only one tag constant deviation
    //return confidence
    public void estimateStandardDeviation(){
        for(int i = 0; i< filteredResults.size(); i++){
            if(filteredResults.get(i).getNumTargets() == 1){
                    filteredResults.get(i).setVisionSD(Constants.kSingleTagStdDevs);
            }else{    
                    filteredResults.get(i).setVisionSD(Constants.kMultiTagStdDevs);
            }
        }
    }


    //send the arraylist to the pose estimator, and any other relative information
    void sendResults(){
        for (int i =0;i < filteredResults.size(); i++){
            Optional<EstimatedRobotPose> currentEst = filteredResults.get(i).visionEst;
            if(currentEst != null && estConsumer != null)
            {
                    estConsumer.accept(currentEst.get().estimatedPose.toPose2d(), Utils.fpgaToCurrentTime(filteredResults.get(i).getTimeStamp()), filteredResults.get(i).getStandardDev());
            }
        }
    }

//     void sendResults() {
//     for (int i = 0; i < filteredResults.size(); i++) {
//         Optional<EstimatedRobotPose> currentEst = filteredResults.get(i).visionEst;
//         if (currentEst != null && currentEst.isPresent() && estConsumer != null) {
//             estConsumer.accept(
//                 currentEst.get().estimatedPose.toPose2d(),
//                 Utils.fpgaToCurrentTime(filteredResults.get(i).getTimeStamp()),
//                 filteredResults.get(i).getStandardDev()
//             );
//         }
//     }
// }
    
@FunctionalInterface
    public static interface EstimateConsumer {
        public void accept(Pose2d pose, double timestamp, Matrix<N3, N1> estimationStdDevs);
    }

}